package de.tum.informatics.www1.artemis.native_app.core.data.service.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.cookieAuth
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRenewedListener
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SessionRenewalDetectionTest {

    private companion object {
        private val REQUEST_URL = Url("https://artemis.example/api/course/courses")
        private const val RENEWED_COOKIE = "jwt=token-2; Path=/; Max-Age=604800; Secure; HttpOnly; SameSite=Lax"
    }

    private val renewals = mutableListOf<Triple<Url, String, String>>()

    private fun client(
        vararg setCookie: String,
        status: HttpStatusCode = HttpStatusCode.OK,
        listener: SessionRenewedListener = SessionRenewedListener { url, sent, renewed ->
            renewals += Triple(url, sent, renewed)
        }
    ): HttpClient = KtorProviderImpl(
        JsonProvider(),
        lazy { SessionRejectedListener { _, _ -> } },
        lazy { listener },
        MockEngine { respond("body", status, headersOf(HttpHeaders.SetCookie, setCookie.toList())) }
    ).ktorClient

    @Test
    fun `GIVEN a request with the token WHEN the response sets a new one THEN the listener gets both`() = runBlocking {
        client("other=1; Path=/", RENEWED_COOKIE).get(REQUEST_URL) { cookieAuth("token-1") }

        assertEquals(listOf(Triple(REQUEST_URL, "token-1", "token-2")), renewals)
    }

    @Test
    fun `GIVEN a request that fails WHEN the response sets a new token THEN the listener is told as well`() = runBlocking {
        runCatching {
            client(RENEWED_COOKIE, status = HttpStatusCode.NotFound).get(REQUEST_URL) { cookieAuth("token-1") }
        }

        assertEquals(1, renewals.size)
    }

    @Test
    fun `GIVEN no new token in the response THEN the listener is not told`() = runBlocking {
        client().get(REQUEST_URL) { cookieAuth("token-1") }
        client("other=1; Path=/").get(REQUEST_URL) { cookieAuth("token-1") }
        // The cookie of a sign-out
        client("jwt=; Path=/; Max-Age=0").get(REQUEST_URL) { cookieAuth("token-1") }

        assertEquals(emptyList<Any>(), renewals)
    }

    @Test
    fun `GIVEN a request without a token WHEN the response sets one THEN it is no renewal`() = runBlocking {
        client(RENEWED_COOKIE).get(REQUEST_URL)

        assertEquals(emptyList<Any>(), renewals)
    }

    @Test
    fun `GIVEN a failing listener THEN the request still succeeds`() = runBlocking {
        val client = client(RENEWED_COOKIE, listener = { _, _, _ -> error("broken") })

        assertEquals("body", client.get(REQUEST_URL) { cookieAuth("token-1") }.bodyAsText())
    }
}
