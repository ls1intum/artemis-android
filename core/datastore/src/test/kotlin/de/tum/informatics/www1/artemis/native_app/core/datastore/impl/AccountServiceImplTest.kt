package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.IOException
import java.util.Base64
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AccountServiceImplTest {

    private val serverUrl = "https://artemis.example"
    private val token = jwt("kate", expiresInDays = 30)

    private val requests = mutableListOf<HttpRequestData>()

    private fun service(
        timeout: Duration = 3.seconds,
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData = { respond("") },
    ): AccountServiceImpl {
        val engine = MockEngine { request ->
            requests += request
            handler(request)
        }
        val ktorProvider = object : KtorProvider {
            // Like the real client, which fails on every non 2xx unless a request says otherwise.
            override val ktorClient = HttpClient(engine) { expectSuccess = true }
        }
        val serverConfigurationService = object : ServerConfigurationService {
            override val serverUrl: Flow<String> = flowOf(this@AccountServiceImplTest.serverUrl)
            override suspend fun updateServerUrl(serverUrl: String) = Unit
        }
        return AccountServiceImpl(RuntimeEnvironment.getApplication(), serverConfigurationService, ktorProvider, timeout)
    }

    private suspend fun AccountService.loggedInToken(): String? =
        (authenticationData.first() as? AccountService.AuthenticationData.LoggedIn)?.authToken

    private suspend fun AccountService.awaitLoggedOut() {
        withTimeout(5.seconds) { authenticationData.first { it is AccountService.AuthenticationData.NotLoggedIn } }
    }

    private suspend fun AccountService.awaitLoggedIn(): String =
        withTimeout(5.seconds) {
            authenticationData.first { it is AccountService.AuthenticationData.LoggedIn }.authToken
        }

    @Test
    fun `GIVEN a token WHEN logging out THEN the server gets a logout with the token as cookie only`() =
        runBlocking {
            val sut = service()
            sut.storeAccessToken(token, rememberMe = true)
            assertEquals(token, sut.awaitLoggedIn())

            sut.logout()

            val request = requests.single()
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("artemis.example", request.url.host)
            assertEquals("/api/core/public/logout", request.url.encodedPath)
            assertEquals("jwt=$token", request.headers[HttpHeaders.Cookie])
            assertEquals(null, request.headers[HttpHeaders.Authorization])
            sut.awaitLoggedOut()
        }

    @Test
    fun `GIVEN a token WHEN logging out THEN the server is called while the token is still stored`() =
        runBlocking {
            lateinit var sut: AccountServiceImpl
            var tokenDuringCall: String? = null
            sut = service {
                tokenDuringCall = sut.loggedInToken()
                respond("")
            }
            sut.storeAccessToken(token, rememberMe = false)
            sut.awaitLoggedIn()

            sut.logout()

            assertEquals(token, tokenDuringCall)
            sut.awaitLoggedOut()
        }

    private fun logoutDeletesTokenDespite(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        runBlocking {
            val sut = service(handler = handler)
            sut.storeAccessToken(token, rememberMe = false)
            sut.awaitLoggedIn()

            sut.logout()

            sut.awaitLoggedOut()
            assertEquals(1, requests.size)
        }

    @Test
    fun `GIVEN an unreachable server WHEN logging out THEN the token is deleted anyway`() =
        logoutDeletesTokenDespite { throw IOException("offline") }

    @Test
    fun `GIVEN a server error WHEN logging out THEN the token is deleted anyway`() =
        logoutDeletesTokenDespite { respondError(HttpStatusCode.InternalServerError) }

    @Test
    fun `GIVEN a 401 from the server WHEN logging out THEN the token is deleted anyway`() =
        logoutDeletesTokenDespite { respondError(HttpStatusCode.Unauthorized) }

    @Test
    fun `GIVEN a server that does not answer WHEN logging out THEN the token is deleted after the timeout`() =
        runBlocking {
            val sut = service(timeout = 200.milliseconds) { awaitCancellation() }
            sut.storeAccessToken(token, rememberMe = false)
            sut.awaitLoggedIn()

            withTimeout(5.seconds) { sut.logout() }

            sut.awaitLoggedOut()
        }

    @Test
    fun `GIVEN no token WHEN logging out THEN the server is not called`() = runBlocking {
        val sut = service()

        sut.logout()

        assertTrue(requests.isEmpty())
        sut.awaitLoggedOut()
    }

    @Test
    fun `GIVEN the current token WHEN the server rejects it THEN it is deleted without calling the server`() =
        runBlocking {
            val sut = service()
            sut.storeAccessToken(token, rememberMe = true)
            sut.awaitLoggedIn()

            sut.onSessionRejected(Url("$serverUrl/api/course/courses"), token)

            sut.awaitLoggedOut()
            assertTrue(requests.isEmpty())
        }

    @Test
    fun `GIVEN parallel rejections WHEN a new login happened in between THEN the new token is kept`() =
        runBlocking {
            val sut = service()
            sut.storeAccessToken(token, rememberMe = false)
            sut.awaitLoggedIn()
            val url = Url("$serverUrl/api/course/courses")

            sut.onSessionRejected(url, token)
            sut.awaitLoggedOut()
            val newToken = jwt("kate", expiresInDays = 29)
            sut.storeAccessToken(newToken, rememberMe = false)
            assertEquals(newToken, sut.awaitLoggedIn())

            // A late answer to a request that was sent with the first token.
            sut.onSessionRejected(url, token)

            assertEquals(newToken, sut.loggedInToken())
        }

    @Test
    fun `GIVEN a rejection WHEN the request did not go to the configured server THEN the token is kept`() =
        runBlocking {
            val sut = service()
            sut.storeAccessToken(token, rememberMe = false)
            sut.awaitLoggedIn()

            listOf(
                "https://other.example/api/course/courses",
                "http://artemis.example/api/course/courses",
                "https://artemis.example:8443/api/course/courses",
                "https://artemis.example.evil.example/api/course/courses",
            ).forEach { sut.onSessionRejected(Url(it), token) }

            assertEquals(token, sut.loggedInToken())
        }

    @Test
    fun `GIVEN a rejection WHEN the token is not the current one THEN the current token is kept`() = runBlocking {
        val sut = service()
        sut.storeAccessToken(token, rememberMe = false)
        sut.awaitLoggedIn()

        sut.onSessionRejected(Url("$serverUrl/api/course/courses"), jwt("kate", expiresInDays = 12))

        assertEquals(token, sut.loggedInToken())
    }

    private fun jwt(subject: String, expiresInDays: Int): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        fun part(json: String) = encoder.encodeToString(json.toByteArray())
        val expiresAt = System.currentTimeMillis() / 1000 + expiresInDays.days.inWholeSeconds
        return "${part("""{"alg":"none"}""")}.${part("""{"sub":"$subject","exp":$expiresAt}""")}.signature"
    }
}
