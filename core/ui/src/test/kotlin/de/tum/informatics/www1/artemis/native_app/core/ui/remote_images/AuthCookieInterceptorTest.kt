package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.BuildConfig
import io.ktor.http.HttpHeaders
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * Drives [AuthCookieUtil.authCookieInterceptor] against a real
 * [MockWebServer] so we can also exercise the strip-first behaviour and
 * confirm the interceptor refuses to let a caller-supplied credential
 * reach a foreign host.
 *
 * Pure JVM; no Android framework calls here.
 */
@Category(UnitTest::class)
class AuthCookieInterceptorTest {

    private val authToken = "signed.jwt.value"

    private lateinit var allowedServer: MockWebServer
    private lateinit var foreignServer: MockWebServer

    @Before
    fun setUp() {
        allowedServer = MockWebServer().also { it.start() }
        foreignServer = MockWebServer().also { it.start() }
    }

    @After
    fun tearDown() {
        allowedServer.shutdown()
        foreignServer.shutdown()
    }

    private fun clientFor(serverUrl: String): OkHttpClient =
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addNetworkInterceptor(
                AuthCookieUtil.authCookieInterceptor(authToken, serverUrl)
            )
            .build()

    private fun pingRequest(url: String): Request = Request.Builder().url(url).build()

    @Test
    fun `cookie is attached on same origin loopback`() {
        // MockWebServer speaks plain http, so the loopback carve-out only
        // kicks in on debug builds. The release variant correctly refuses
        // this request, covered by [cookie is not attached in release].
        assumeTrue(BuildConfig.DEBUG)
        allowedServer.enqueue(MockResponse().setBody("ok"))
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val client = clientFor(serverUrl)

        client.newCall(pingRequest("$serverUrl/pixel.png")).execute().close()

        val sent: RecordedRequest = allowedServer.takeRequest()
        assertEquals("jwt=$authToken", sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `cookie is not attached in release build even on loopback`() {
        assumeTrue(!BuildConfig.DEBUG)
        allowedServer.enqueue(MockResponse().setBody("ok"))
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val client = clientFor(serverUrl)

        client.newCall(pingRequest("$serverUrl/pixel.png")).execute().close()

        val sent = allowedServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `cookie is not attached to foreign host`() {
        foreignServer.enqueue(MockResponse().setBody("ok"))
        val allowedUrl = allowedServer.url("/").toString().trimEnd('/')
        val client = clientFor(allowedUrl)

        client.newCall(pingRequest(foreignServer.url("/pixel.png").toString())).execute().close()

        val sent = foreignServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `caller supplied cookie is stripped on foreign request`() {
        foreignServer.enqueue(MockResponse().setBody("ok"))
        val allowedUrl = allowedServer.url("/").toString().trimEnd('/')
        val client = clientFor(allowedUrl)

        val tainted = Request.Builder()
            .url(foreignServer.url("/pixel.png"))
            .addHeader(HttpHeaders.Cookie, "jwt=stolen")
            .build()

        client.newCall(tainted).execute().close()

        val sent = foreignServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `caller supplied authorization headers are stripped on foreign request`() {
        foreignServer.enqueue(MockResponse().setBody("ok"))
        val allowedUrl = allowedServer.url("/").toString().trimEnd('/')
        val client = clientFor(allowedUrl)

        val tainted = Request.Builder()
            .url(foreignServer.url("/pixel.png"))
            .addHeader(HttpHeaders.Authorization, "Bearer stolen")
            .addHeader("Proxy-Authorization", "Basic c3RvbGVuOg==")
            .build()

        client.newCall(tainted).execute().close()

        val sent = foreignServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Authorization))
        assertNull(sent.getHeader("Proxy-Authorization"))
    }

    @Test
    fun `cross host redirect is not followed and foreign host sees nothing`() {
        val foreignUrl = foreignServer.url("/pixel.png").toString()
        allowedServer.enqueue(
            MockResponse().setResponseCode(302).addHeader("Location", foreignUrl)
        )
        val allowedUrl = allowedServer.url("/").toString().trimEnd('/')
        val client = clientFor(allowedUrl)

        val response = client.newCall(pingRequest("$allowedUrl/redirect")).execute()
        response.close()

        // The original 302 is returned to the caller
        assertEquals(302, response.code)
        // The foreign server was never contacted
        assertEquals(0, foreignServer.requestCount)
    }

    @Test
    fun `blank token never attaches cookie on same origin`() {
        allowedServer.enqueue(MockResponse().setBody("ok"))
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addNetworkInterceptor(
                AuthCookieUtil.authCookieInterceptor("   ", serverUrl)
            )
            .build()

        client.newCall(pingRequest("$serverUrl/pixel.png")).execute().close()

        val sent = allowedServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Cookie))
    }
}
