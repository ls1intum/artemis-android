package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.impl.LogoutServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.UnsubscribeFromNotificationsWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.impl.NotificationSettingsServiceImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The unsubscribe work runs through the real network service against a fake server.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class UnsubscribeFromNotificationsWorkerTest {

    private companion object {
        private const val SERVER_URL = "https://artemis.example/"
        private const val FIREBASE_TOKEN = "fcm-token"
        private val TOKEN_HASH = hashFirebaseToken(FIREBASE_TOKEN)
        private const val UNSUBSCRIBE = "DELETE /api/notification/push_notification/unregister"
        private const val LOGOUT = "POST /api/core/public/logout"
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val requests = mutableListOf<HttpRequestData>()

    /**
     * The session that is admitted when the work runs.
     */
    private var currentSession: SessionToken? = null
    private var isPushEnabled = true

    private val sessionGate: SessionGate = mockk {
        coEvery { awaitSnapshot() } answers { currentSession?.let { SessionSnapshot(it, 1, "next-jwt") } }
    }
    private val configurationService: PushNotificationConfigurationService = mockk {
        every { getArePushNotificationsEnabledFlow(any()) } answers { flowOf(isPushEnabled) }
    }

    @Test
    fun `a confirmed unsubscribe removes exactly its own operation`() = runBlocking {
        val journal = journalWithOperations("op-1", "op-2")

        val result = worker(respondWith(HttpStatusCode.OK), journal, operationId = "op-1").doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(mapOf(TOKEN_HASH to setOf("op-2")), journal.outstandingUnsubscribes())
        // The server only accepts the unsubscribe while the session has not ended.
        assertEquals(listOf(UNSUBSCRIBE, LOGOUT), requestLines())
        assertTrue(requests.all { it.headers[HttpHeaders.Cookie] == "jwt=jwt" })
    }

    @Test
    fun `network errors, timeouts, rate limits and server errors are retried`() = runBlocking {
        val retried = listOf(
            HttpStatusCode.RequestTimeout,
            HttpStatusCode.TooManyRequests,
            HttpStatusCode.InternalServerError,
            HttpStatusCode.ServiceUnavailable
        )
        for (status in retried) {
            val journal = journalWithOperations("op-1")
            val result = worker(respondWith(status), journal, operationId = "op-1").doWork()

            assertEquals(ListenableWorker.Result.retry(), result, "$status")
            assertEquals(mapOf(TOKEN_HASH to setOf("op-1")), journal.outstandingUnsubscribes(), "$status")
        }
        assertTrue(LOGOUT !in requestLines())

        val journal = journalWithOperations("op-1")
        val result = worker({ throw IOException("connection reset") }, journal, "op-1").doWork()
        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(mapOf(TOKEN_HASH to setOf("op-1")), journal.outstandingUnsubscribes())
    }

    @Test
    fun `other rejections fail and keep the operation outstanding`() = runBlocking {
        val rejected = listOf(
            HttpStatusCode.BadRequest,
            HttpStatusCode.Unauthorized,
            HttpStatusCode.Forbidden,
            HttpStatusCode.NotFound
        )
        for (status in rejected) {
            val journal = journalWithOperations("op-1")
            val result = worker(respondWith(status), journal, operationId = "op-1").doWork()

            assertEquals(ListenableWorker.Result.failure(), result, "$status")
            // The outcome is uncertain, the registration may still exist.
            assertEquals(mapOf(TOKEN_HASH to setOf("op-1")), journal.outstandingUnsubscribes(), "$status")
            assertEquals(LOGOUT, requestLines().last(), "$status")
        }
    }

    @Test
    fun `a retried logout does not unsubscribe a registration of the next login`() = runBlocking {
        val journal = journalWithOperations("op-1")
        val failingLogout: MockRequestHandler = { request ->
            respond("", if (request.method == HttpMethod.Post) HttpStatusCode.BadGateway else HttpStatusCode.OK)
        }

        assertEquals(ListenableWorker.Result.retry(), worker(failingLogout, journal, "op-1").doWork())
        assertEquals(ListenableWorker.Result.success(), worker(respondWith(HttpStatusCode.OK), journal, "op-1").doWork())

        assertEquals(listOf(UNSUBSCRIBE, LOGOUT, LOGOUT), requestLines())
    }

    @Test
    fun `without a firebase token only the session is ended`() = runBlocking {
        val worker = worker(
            respondWith(HttpStatusCode.OK),
            InMemoryPushTokenJournal(),
            operationId = "op-1",
            firebaseToken = null
        )

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertEquals(listOf(LOGOUT), requestLines())
    }

    @Test
    fun `a late unsubscribe keeps the registration of the next login of the same user`() = runBlocking {
        val journal = journalWithOperations("op-1")
        currentSession = SessionToken(SERVER_URL, "alice", 2)

        val result = worker(respondWith(HttpStatusCode.OK), journal, operationId = "op-1").doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        // The previous session is still ended.
        assertEquals(listOf(LOGOUT), requestLines())
        assertTrue(journal.outstandingUnsubscribes().isEmpty())
    }

    @Test
    fun `a late unsubscribe is sent if the next login does not use its registration`() = runBlocking {
        val next = listOf(
            SessionToken(SERVER_URL, "bob", 2) to true,
            SessionToken("https://other.example/", "alice", 2) to true,
            SessionToken(SERVER_URL, "alice", 2) to false
        )
        for ((session, isEnabled) in next) {
            requests.clear()
            currentSession = session
            isPushEnabled = isEnabled

            worker(respondWith(HttpStatusCode.OK), journalWithOperations("op-1"), operationId = "op-1").doWork()

            assertEquals(listOf(UNSUBSCRIBE, LOGOUT), requestLines(), "$session, push enabled: $isEnabled")
        }
    }

    @Test
    fun `incomplete work fails without a request`() = runBlocking {
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns workDataOf(UnsubscribeFromNotificationsWorker.SERVER_URL_KEY to SERVER_URL)
        }
        val worker = UnsubscribeFromNotificationsWorker(
            context,
            parameters,
            NotificationSettingsServiceImpl(ktorProvider(respondWith(HttpStatusCode.OK))),
            InMemoryPushTokenJournal(),
            configurationService,
            sessionGate,
            LogoutServiceImpl(ktorProvider(respondWith(HttpStatusCode.OK)))
        )

        assertEquals(ListenableWorker.Result.failure(), worker.doWork())
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `the persistent journal acknowledges only the given operation`() = runBlocking {
        val journal = DataStorePushTokenJournal(context)
        val tokenHash = hashFirebaseToken("token-${System.nanoTime()}")
        journal.recordOutstandingUnsubscribe(tokenHash, "op-1")
        journal.recordOutstandingUnsubscribe(tokenHash, "op-2")

        journal.acknowledgeUnsubscribe(tokenHash, "op-1")
        journal.markTainted(tokenHash)

        assertEquals(setOf("op-2"), journal.outstandingUnsubscribes()[tokenHash])
        assertTrue(tokenHash in journal.taintedTokenHashes())
    }

    private suspend fun journalWithOperations(vararg operationIds: String): InMemoryPushTokenJournal =
        InMemoryPushTokenJournal().apply {
            operationIds.forEach { recordOutstandingUnsubscribe(TOKEN_HASH, it) }
        }

    private fun respondWith(status: HttpStatusCode): MockRequestHandler = { respond("", status) }

    private fun requestLines(): List<String> = requests.map { "${it.method.value} ${it.url.encodedPath}" }

    private fun ktorProvider(handler: MockRequestHandler): KtorProvider {
        val engine = MockEngine { request ->
            requests += request
            handler(request)
        }
        val client = HttpClient(engine) {
            // Like the app's client: rejected requests throw.
            expectSuccess = true
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
        return object : KtorProvider {
            override val ktorClient: HttpClient = client
        }
    }

    private fun worker(
        handler: MockRequestHandler,
        journal: PushTokenJournal,
        operationId: String,
        firebaseToken: String? = FIREBASE_TOKEN
    ): UnsubscribeFromNotificationsWorker {
        val ktorProvider = ktorProvider(handler)
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns workDataOf(
                UnsubscribeFromNotificationsWorker.SERVER_URL_KEY to SERVER_URL,
                UnsubscribeFromNotificationsWorker.LOGIN_NAME_KEY to "alice",
                UnsubscribeFromNotificationsWorker.AUTH_TOKEN_KEY to "jwt",
                UnsubscribeFromNotificationsWorker.FIREBASE_TOKEN_KEY to firebaseToken,
                UnsubscribeFromNotificationsWorker.TOKEN_HASH_KEY to firebaseToken?.let { hashFirebaseToken(it) },
                UnsubscribeFromNotificationsWorker.OPERATION_ID_KEY to operationId
            )
        }
        return UnsubscribeFromNotificationsWorker(
            context,
            parameters,
            NotificationSettingsServiceImpl(ktorProvider),
            journal,
            configurationService,
            sessionGate,
            LogoutServiceImpl(ktorProvider)
        )
    }
}
