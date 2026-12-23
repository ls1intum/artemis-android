package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkContinuation
import androidx.work.WorkManager
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.impl.NotificationSettingsServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.unsubscribeFromNotifications
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.post
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.serialization.kotlinx.json.json
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class WorkManagerPushNotificationJobServiceTest {

    private val serverUrl = "https://artemis.example"
    private val token = "session-token"
    private val firebaseToken = "firebase-token"

    /** Every request of the sign-out, in the order the server saw them. */
    private val requests = mutableListOf<String>()

    private val workContinuation = mockk<WorkContinuation>(relaxed = true)
    private val workManager = mockk<WorkManager>(relaxed = true) {
        every {
            beginUniqueWork(any<String>(), any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>())
        } returns workContinuation
    }

    private val requestData = mutableListOf<HttpRequestData>()

    private val client = { handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData ->
        HttpClient(MockEngine { request ->
            requests += "${request.method.value} ${request.url.encodedPath}"
            requestData += request
            handler(request)
        }) {
            // Like the shared client.
            expectSuccess = true
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
    }
    private fun context(authToken: String): ArtemisContextProvider = object : ArtemisContextProvider {
        override val stateFlow: StateFlow<ArtemisContext> =
            MutableStateFlow(ArtemisContextImpl.LoggedIn(serverUrl, authToken, "kate"))

        override fun setCourseId(courseId: Long) = Unit
        override fun clearCourseId() = Unit
    }

    private fun sut(
        authToken: String = token,
        // Real time, so it must not run out while a slow machine still starts the test environment.
        timeout: Duration = 1.minutes,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
    ): Pair<WorkManagerPushNotificationJobService, HttpClient> {
        val httpClient = client(handler)
        val ktorProvider = object : KtorProvider {
            override val ktorClient = httpClient
        }
        val service = WorkManagerPushNotificationJobService(
            RuntimeEnvironment.getApplication(),
            context(authToken),
            NotificationSettingsServiceImpl(ktorProvider),
            timeout,
        ) { workManager }
        return service to httpClient
    }

    private val configurationService = mockk<PushNotificationConfigurationService> {
        every { firebaseToken } returns flowOf(this@WorkManagerPushNotificationJobServiceTest.firebaseToken)
    }

    /** The sign-out as the call sites do it: unsubscribe, then the logout request of the account service. */
    private suspend fun signOut(service: WorkManagerPushNotificationJobService, httpClient: HttpClient) {
        unsubscribeFromNotifications(configurationService, service)
        httpClient.post("$serverUrl/api/core/public/logout")
    }

    private fun verifyJobScheduled(times: Int) = verify(exactly = times) {
        workManager.beginUniqueWork(any<String>(), any<ExistingWorkPolicy>(), any<OneTimeWorkRequest>())
    }

    @Test
    fun `GIVEN a token WHEN signing out THEN the unregistration with the token is sent before the logout`() =
        runBlocking {
            val (service, httpClient) = sut { respond("") }

            signOut(service, httpClient)

            assertEquals(
                listOf("DELETE /api/notification/push_notification/unregister", "POST /api/core/public/logout"),
                requests
            )
            val unregister = requestData.first()
            assertEquals(HttpMethod.Delete, unregister.method)
            assertEquals("jwt=$token", unregister.headers[HttpHeaders.Cookie])
            assertTrue((unregister.body as TextContent).text.contains(firebaseToken))
            verifyJobScheduled(0)
        }

    @Test
    fun `GIVEN a failing unregistration WHEN signing out THEN the logout is still sent and a job is scheduled`() =
        runBlocking {
            val failures = listOf<suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData>(
                { respondError(HttpStatusCode.InternalServerError) },
                { throw IOException("offline") },
            )
            failures.forEach { failure ->
                requests.clear()
                val (service, httpClient) = sut { request ->
                    if (request.method == HttpMethod.Delete) failure(request) else respond("")
                }

                signOut(service, httpClient)

                assertEquals(
                    listOf("DELETE /api/notification/push_notification/unregister", "POST /api/core/public/logout"),
                    requests
                )
            }
            verifyJobScheduled(2)
        }

    @Test
    fun `GIVEN an unregistration that does not answer WHEN signing out THEN the logout follows after the timeout`() =
        runBlocking {
            val (service, httpClient) = sut(timeout = 200.milliseconds) { request ->
                if (request.method == HttpMethod.Delete) awaitCancellation() else respond("")
            }

            signOut(service, httpClient)

            assertEquals("POST /api/core/public/logout", requests.last())
            verifyJobScheduled(1)
        }

    @Test
    fun `GIVEN a 401 for the unregistration WHEN signing out THEN no job is scheduled that would retry`() =
        runBlocking {
            val (service, httpClient) = sut { request ->
                if (request.method == HttpMethod.Delete) respondError(HttpStatusCode.Unauthorized) else respond("")
            }

            signOut(service, httpClient)

            verifyJobScheduled(0)
            assertEquals(1, requests.count { it.startsWith("DELETE") })
        }

    @Test
    fun `GIVEN no token WHEN signing out THEN nothing is sent directly and the job is scheduled as before`() =
        runBlocking {
            val (service, _) = sut(authToken = "") { respond("") }

            unsubscribeFromNotifications(configurationService, service)

            assertTrue(requests.isEmpty())
            verifyJobScheduled(1)
        }
}
