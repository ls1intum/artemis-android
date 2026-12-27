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
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The account data cache is written for the session whose credentials loaded the account, only while it is current.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AccountDataCacheSessionTest {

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

    @Test
    fun `an account response that arrives after its session ended is not cached`() = runBlocking {
        gate.begin(serverUrl, "carol", persistent = true)
        val requestStarted = CompletableDeferred<String?>()
        val response = CompletableDeferred<Unit>()
        val service = service { cookie ->
            requestStarted.complete(cookie)
            response.await()
        }

        val load = async(Dispatchers.Default) { service.getAccountData() }
        // The request uses the credentials of the session it was started in.
        assertEquals("jwt=carol", withTimeout(5_000) { requestStarted.await() })

        val carol = gate.currentSnapshot()!!.token
        gate.retire(carol, null, RetireReason.LOGOUT)
        gate.begin(serverUrl, "dave", persistent = true)
        response.complete(Unit)

        assertTrue(withTimeout(5_000) { load.await() } is NetworkResponse.Response)
        artemisContext.value = ArtemisContextImpl.LoggedIn(serverUrl, "carol", "carol")
        assertNull(service.getCachedAccountData())
    }

    @Test
    fun `the cached account stays available for its login after the server has renewed the token`() = runBlocking {
        gate.begin(serverUrl, "alice", persistent = true)
        val service = service { }

        assertTrue(service.getAccountData() is NetworkResponse.Response)

        artemisContext.value = ArtemisContextImpl.LoggedIn(serverUrl, "renewed", "alice")
        assertEquals("alice", service.getCachedAccountData()?.username)
        artemisContext.value = ArtemisContextImpl.LoggedIn(serverUrl, "alice", "bob")
        assertNull(service.getCachedAccountData())
        artemisContext.value = ArtemisContextImpl.LoggedIn("https://other.example", "alice", "alice")
        assertNull(service.getCachedAccountData())
    }

    @Test
    fun `an account response of the current session is cached`() = runBlocking {
        gate.begin(serverUrl, "alice", persistent = true)
        val service = service { }

        assertTrue(service.getAccountData() is NetworkResponse.Response)

        artemisContext.value = ArtemisContextImpl.LoggedIn(serverUrl, "alice", "alice")
        assertEquals("alice", service.getCachedAccountData()?.username)
    }

    private fun service(onRequest: suspend (cookie: String?) -> Unit): AccountDataServiceImpl {
        val client = HttpClient(MockEngine { request ->
            onRequest(request.headers[HttpHeaders.Cookie])
            respond(
                content = """{"id": 1, "login": "alice"}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }) {
            install(ContentNegotiation) {
                json(jsonProvider.applicationJsonConfiguration)
            }
        }
        val ktorProvider = object : KtorProvider {
            override val ktorClient: HttpClient = client
        }
        return AccountDataServiceImpl(context, ktorProvider, artemisContextProvider, jsonProvider, gate)
    }
}
