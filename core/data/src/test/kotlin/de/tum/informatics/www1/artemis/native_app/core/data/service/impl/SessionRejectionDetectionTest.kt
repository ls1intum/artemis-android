package de.tum.informatics.www1.artemis.native_app.core.data.service.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.cookieAuth
import de.tum.informatics.www1.artemis.native_app.core.data.jwtFromCookieHeader
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRenewedListener
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SessionRejectionDetectionTest {

    private val rejections = mutableListOf<Pair<Url, String>>()

    private fun provider(engine: MockEngine): KtorProvider = KtorProviderImpl(
        JsonProvider(),
        lazy { SessionRejectedListener { url, token -> rejections += url to token } },
        lazy { SessionRenewedListener { _, _, _ -> } },
        engine
    )

    private fun unauthorized(headers: Headers = headersOf()) = MockEngine {
        respondError(HttpStatusCode.Unauthorized, headers = headers)
    }

    @Test
    fun `GIVEN a request with the token WHEN the server answers 401 THEN the listener gets the token and url`() =
        runBlocking {
            val client = provider(unauthorized()).ktorClient

            assertThrows(ClientRequestException::class.java) {
                runBlocking { client.get("https://artemis.example/api/course/courses") { cookieAuth("token-1") } }
            }

            assertEquals(1, rejections.size)
            assertEquals("token-1", rejections.single().second)
            assertEquals("artemis.example", rejections.single().first.host)
        }

    @Test
    fun `GIVEN a request without the token WHEN the server answers 401 THEN the listener is not told`() =
        runBlocking {
            val client = provider(unauthorized()).ktorClient

            assertThrows(ClientRequestException::class.java) {
                runBlocking { client.get("https://artemis.example/api/course/courses") }
            }

            assertEquals(0, rejections.size)
        }

    @Test
    fun `GIVEN authentication endpoints WHEN the server answers 401 THEN the listener is not told`() =
        runBlocking {
            val client = provider(unauthorized()).ktorClient

            listOf(
                "https://artemis.example/api/core/public/authenticate",
                "https://artemis.example/api/core/public/logout",
                "https://artemis.example/api/core/public/saml2",
                "https://artemis.example/api/core/public/exchange-code",
                "https://artemis.example/login/webauthn",
                "https://artemis.example/webauthn/authenticate/options",
            ).forEach { url ->
                assertThrows(ClientRequestException::class.java) {
                    runBlocking { client.post(url) { cookieAuth("token-1") } }
                }
            }

            assertEquals(0, rejections.size)
        }

    @Test
    fun `GIVEN the public account endpoint WHEN the server answers 401 THEN the listener is told`() =
        runBlocking {
            val client = provider(unauthorized()).ktorClient

            assertThrows(ClientRequestException::class.java) {
                runBlocking { client.get("https://artemis.example/api/core/public/account") { cookieAuth("token-1") } }
            }

            assertEquals(1, rejections.size)
        }

    @Test
    fun `GIVEN a 401 with a WWW-Authenticate header WHEN requesting THEN the listener is not told`() =
        runBlocking {
            val client = provider(
                unauthorized(headersOf(HttpHeaders.WWWAuthenticate, "Basic realm=\"proxy\""))
            ).ktorClient

            assertThrows(ClientRequestException::class.java) {
                runBlocking { client.get("https://artemis.example/api/course/courses") { cookieAuth("token-1") } }
            }

            assertEquals(0, rejections.size)
        }

    @Test
    fun `GIVEN other error statuses and successes WHEN requesting THEN the listener is not told`() =
        runBlocking {
            val statuses = listOf(HttpStatusCode.Forbidden, HttpStatusCode.NotFound, HttpStatusCode.InternalServerError)
            statuses.forEach { status ->
                val client = provider(MockEngine { respondError(status) }).ktorClient
                runCatching { client.get("https://artemis.example/api/x") { cookieAuth("token-1") } }
            }
            provider(MockEngine { respond("ok") }).ktorClient
                .get("https://artemis.example/api/x") { cookieAuth("token-1") }

            assertEquals(0, rejections.size)
        }

    @Test
    fun `GIVEN a failing listener WHEN the server answers 401 THEN the request still fails with the 401`() =
        runBlocking {
            val client = KtorProviderImpl(
                JsonProvider(),
                lazy { SessionRejectedListener { _, _ -> error("broken") } },
                lazy { SessionRenewedListener { _, _, _ -> } },
                unauthorized()
            ).ktorClient

            val e = assertThrows(ClientRequestException::class.java) {
                runBlocking { client.get("https://artemis.example/api/x") { cookieAuth("token-1") } }
            }

            assertEquals(HttpStatusCode.Unauthorized, e.response.status)
        }

    @Test
    fun `jwtFromCookieHeader reads the jwt cookie`() {
        assertEquals("abc.def", jwtFromCookieHeader("jwt=abc.def"))
        assertEquals("abc", jwtFromCookieHeader("a=b; jwt=abc"))
        assertEquals(null, jwtFromCookieHeader("jwt="))
        assertEquals(null, jwtFromCookieHeader("session=x"))
        assertEquals(null, jwtFromCookieHeader(null))
    }
}
