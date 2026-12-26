package de.tum.informatics.www1.artemis.native_app.core.data.service.network.impl

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.DecodedCredentials
import de.tum.informatics.www1.artemis.native_app.core.common.session.RetireReason
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionCredentialStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournal
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournalStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.StoredCredentials
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.time.Instant

/**
 * What the app believes about the decision on the use of AI must never contradict what the server confirmed.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AiSelectionUpdateTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val jsonProvider = JsonProvider()

    private val serverUrl = "https://artemis.example"

    private val gate = SessionGate(
        journalStore = object : SessionJournalStore {
            private var stored = SessionJournal()

            override suspend fun read(): SessionJournal = stored

            override suspend fun write(journal: SessionJournal) {
                stored = journal
            }
        },
        credentialStore = object : SessionCredentialStore {
            private var stored: StoredCredentials? = null

            override suspend fun read(): StoredCredentials? = stored

            override suspend fun write(jwt: String, persistent: Boolean) {
                stored = StoredCredentials(jwt, persistent)
            }

            override suspend fun remove() {
                stored = null
            }

            // The test JWT is the login name and never expires.
            override fun decode(jwt: String): DecodedCredentials = DecodedCredentials(jwt, null)
        },
        environment = object : SessionEnvironment {
            override suspend fun currentServerUrl(): String = serverUrl

            override fun cleanups(): List<SessionEndCleanup> = emptyList()

            override fun restoreHooks(): List<SessionRestoreHook> = emptyList()
        },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    )

    /**
     * The cache is read with the credentials of the current context.
     */
    private val artemisContext = MutableStateFlow<ArtemisContext>(ArtemisContextImpl.Empty)

    private val artemisContextProvider = object : ArtemisContextProvider {
        override val stateFlow: StateFlow<ArtemisContext> = artemisContext
        override fun setCourseId(courseId: Long) = Unit
        override fun clearCourseId() = Unit
    }

    private val server = FakeServer()

    private val service by lazy { service() }

    private suspend fun signIn(login: String = "alice") {
        gate.begin(serverUrl, login, persistent = true)
        artemisContext.value = ArtemisContextImpl.LoggedIn(serverUrl, login, login)
    }

    private suspend fun cachedSelection(): AiSelectionDecision? = service.getCachedAccountData()?.selectedLLMUsage

    @Test
    fun `a decision is sent to the server and cached with the time of the server`() = runBlocking {
        signIn()
        service.getAccountData()

        val result = service.updateAiSelection(AiSelectionDecision.CloudAi)

        assertEquals(listOf("PUT /api/account/users/select-llm-usage {\"selection\":\"CLOUD_AI\"}"), server.updates)
        assertEquals(AiSelectionUpdateResult.Saved(AiSelectionDecision.CloudAi, Instant.parse(TIMESTAMP)), result)
        assertEquals(AiSelectionDecision.CloudAi, cachedSelection())
        assertEquals("alice", service.getCachedAccountData()?.username)
    }

    @Test
    fun `a refused decision leaves the previous one in place`() = runBlocking {
        signIn()
        server.selection = "NO_AI"
        service.getAccountData()
        server.onUpdate = { HttpStatusCode.BadRequest }

        assertEquals(AiSelectionUpdateResult.Rejected, service.updateAiSelection(AiSelectionDecision.CloudAi))
        assertEquals(AiSelectionDecision.NoAi, cachedSelection())
    }

    @Test
    fun `a saved decision is kept if the account cannot be loaded afterwards`() = runBlocking {
        signIn()
        server.selection = "CLOUD_AI"
        service.getAccountData()
        server.onLoad = { throw IOException("offline") }

        val result = service.updateAiSelection(AiSelectionDecision.NoAi)

        assertEquals(AiSelectionUpdateResult.Saved(AiSelectionDecision.NoAi, null), result)
        assertEquals(AiSelectionDecision.NoAi, cachedSelection())
        assertEquals(null, service.getCachedAccountData()?.selectedLLMUsageTimestamp)
    }

    @Test
    fun `a saved decision is reported without a cached account`() = runBlocking {
        signIn("without-cache")
        server.onLoad = { throw IOException("offline") }

        val result = service.updateAiSelection(AiSelectionDecision.NoAi)

        assertEquals(AiSelectionUpdateResult.Saved(AiSelectionDecision.NoAi, null), result)
        assertEquals(null, service.getCachedAccountData())
    }

    @Test
    fun `a decision whose answer got lost is found on the server`() = runBlocking {
        signIn()
        server.onUpdate = { body ->
            server.save(body)
            throw IOException("connection lost")
        }

        val result = service.updateAiSelection(AiSelectionDecision.LocalAi)

        assertEquals(AiSelectionUpdateResult.Saved(AiSelectionDecision.LocalAi, Instant.parse(TIMESTAMP)), result)
        assertEquals(AiSelectionDecision.LocalAi, cachedSelection())
    }

    @Test
    fun `an unanswered decision the server does not report stays unconfirmed`() = runBlocking {
        signIn()
        server.selection = "LOCAL_AI"
        server.onUpdate = { HttpStatusCode.InternalServerError }

        val result = service.updateAiSelection(AiSelectionDecision.CloudAi)

        assertEquals(
            AiSelectionUpdateResult.Unconfirmed(
                AiSelectionUpdateResult.Unconfirmed.ServerState(
                    AiSelectionDecision.LocalAi,
                    Instant.parse(TIMESTAMP)
                )
            ),
            result
        )
        assertEquals(AiSelectionDecision.LocalAi, cachedSelection())
    }

    @Test
    fun `an unanswered decision stays unconfirmed if the server cannot be reached`() = runBlocking {
        signIn()
        server.selection = "NO_AI"
        service.getAccountData()
        server.onUpdate = { throw IOException("offline") }
        server.onLoad = { throw IOException("offline") }

        assertEquals(
            AiSelectionUpdateResult.Unconfirmed(serverState = null),
            service.updateAiSelection(AiSelectionDecision.CloudAi)
        )
        // Opening the screen again must not show the decision from before as the current one.
        assertEquals(null, cachedSelection())
        assertEquals("alice", service.getCachedAccountData()?.username)
    }

    @Test
    fun `a decision this version does not know is not replaced by the requested one`() = runBlocking {
        signIn()
        server.onUpdate = {
            server.selection = "SOMETHING_NEW"
            HttpStatusCode.OK
        }

        val result = service.updateAiSelection(AiSelectionDecision.CloudAi)

        assertEquals(AiSelectionUpdateResult.Saved(null, Instant.parse(TIMESTAMP)), result)
        assertEquals(null, cachedSelection())
    }

    @Test
    fun `decisions of two screens reach the server in the order they were made`() = runBlocking {
        signIn()
        val firstStarted = CompletableDeferred<Unit>()
        val answerFirst = CompletableDeferred<Unit>()
        server.onUpdate = { body ->
            if (server.updates.size == 1) {
                firstStarted.complete(Unit)
                answerFirst.await()
            }
            server.save(body)
            HttpStatusCode.OK
        }

        val closedScreen = launch(Dispatchers.Default) { service.updateAiSelection(AiSelectionDecision.CloudAi) }
        withTimeout(5_000) { firstStarted.await() }
        closedScreen.cancel()
        // Unconfined, so both wait for the first decision before it is answered.
        val account = async(Dispatchers.Unconfined) { service.getAccountData() }
        val second = async(Dispatchers.Unconfined) { service.updateAiSelection(AiSelectionDecision.NoAi) }
        assertEquals(1, server.updates.size)
        answerFirst.complete(Unit)

        assertEquals(
            AiSelectionUpdateResult.Saved(AiSelectionDecision.NoAi, Instant.parse(TIMESTAMP)),
            withTimeout(5_000) { second.await() }
        )
        assertEquals("NO_AI", server.selection)
        assertNotEquals(null, withTimeout(5_000) { account.await() }.orThrow().selectedLLMUsage)
        assertEquals(AiSelectionDecision.NoAi, cachedSelection())
    }

    @Test
    fun `an account requested before the decision does not bring the old one back`() = runBlocking {
        signIn()
        server.selection = "CLOUD_AI"
        val loadStarted = CompletableDeferred<Unit>()
        val answerLoad = CompletableDeferred<Unit>()
        server.onLoad = {
            // Only the first request is slow. It carries the state before the decision.
            server.onLoad = {}
            loadStarted.complete(Unit)
            answerLoad.await()
        }
        val earlyLoad = async(Dispatchers.Default) { service.getAccountData() }
        withTimeout(5_000) { loadStarted.await() }

        service.updateAiSelection(AiSelectionDecision.NoAi)
        answerLoad.complete(Unit)

        val account = withTimeout(5_000) { earlyLoad.await() }.orThrow()
        assertEquals(AiSelectionDecision.NoAi, account.selectedLLMUsage)
        assertEquals("alice", account.username)
        assertEquals(AiSelectionDecision.NoAi, cachedSelection())
    }

    @Test
    fun `leaving the screen while saving does not lose the decision`() = runBlocking {
        signIn()
        server.selection = "CLOUD_AI"
        service.getAccountData()
        val updateStarted = CompletableDeferred<Unit>()
        val answerUpdate = CompletableDeferred<Unit>()
        server.onUpdate = { body ->
            updateStarted.complete(Unit)
            answerUpdate.await()
            server.save(body)
            HttpStatusCode.OK
        }

        val screen = launch(Dispatchers.Default) { service.updateAiSelection(AiSelectionDecision.NoAi) }
        withTimeout(5_000) { updateStarted.await() }
        screen.cancel()
        answerUpdate.complete(Unit)
        withTimeout(5_000) { screen.cancelAndJoin() }

        assertEquals(AiSelectionDecision.NoAi, cachedSelection())
    }

    @Test
    fun `a decision of an ended session is neither reported nor cached for the next one`() = runBlocking {
        signIn("bob")
        server.selection = "CLOUD_AI"
        service.getAccountData()
        server.onUpdate = { body ->
            gate.retire(gate.currentSnapshot()!!.token, null, RetireReason.LOGOUT)
            signIn("carol")
            server.save(body)
            HttpStatusCode.OK
        }

        val result = service.updateAiSelection(AiSelectionDecision.NoAi)

        assertEquals(AiSelectionUpdateResult.SessionEnded, result)
        assertEquals(null, service.getCachedAccountData())
        artemisContext.value = ArtemisContextImpl.LoggedIn(serverUrl, "bob", "bob")
        assertEquals(AiSelectionDecision.CloudAi, cachedSelection())
    }

    private class FakeServer {
        var selection: String? = null
        val updates = mutableListOf<String>()
        var onLoad: suspend () -> Unit = {}
        var onUpdate: suspend (body: String) -> HttpStatusCode = { body ->
            save(body)
            HttpStatusCode.OK
        }

        fun save(body: String) {
            selection = body.substringAfter(":\"").substringBefore("\"")
        }
    }

    private fun service(): AccountDataServiceImpl {
        val client = HttpClient(MockEngine { request ->
            if (request.method == HttpMethod.Put) {
                val body = request.body.toByteArray().decodeToString()
                server.updates += "PUT ${request.url.encodedPath} $body"
                respond(content = "", status = server.onUpdate(body))
            } else {
                val decision = server.selection
                    ?.let { """, "selectedLLMUsage": "$it", "selectedLLMUsageTimestamp": "$TIMESTAMP"""" }
                    .orEmpty()
                server.onLoad()
                respond(
                    content = """{"id": 1, "login": "alice"$decision}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        }) {
            expectSuccess = true
            install(ContentNegotiation) {
                json(jsonProvider.applicationJsonConfiguration)
            }
        }
        val ktorProvider = object : KtorProvider {
            override val ktorClient: HttpClient = client
        }
        return AccountDataServiceImpl(context, ktorProvider, artemisContextProvider, jsonProvider, gate)
    }

    private companion object {
        private const val TIMESTAMP = "2026-12-01T10:00:00Z"
    }
}
