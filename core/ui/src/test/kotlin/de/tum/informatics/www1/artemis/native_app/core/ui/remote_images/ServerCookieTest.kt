package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import coil3.network.httpHeaders
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.BaseImageProviderImpl
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import java.util.concurrent.TimeUnit
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ServerCookieTest {

    private val serverUrl = "https://artemis.example.org/"
    private val token = "token"

    private val server = MockWebServer()
    private val otherServer = MockWebServer()

    @Before
    fun setUp() {
        server.start()
        otherServer.start()
    }

    @After
    fun tearDown() {
        server.close()
        otherServer.close()
    }

    @Test
    fun `test GIVEN a url on the server WHEN creating the cookie header THEN the cookie is returned`() {
        assertEquals("jwt=token", serverCookieHeader("https://artemis.example.org/api/core/files/a.png", serverUrl, token))
        assertEquals("jwt=token", serverCookieHeader("https://ARTEMIS.example.org:443/a.png", serverUrl, token))
    }

    @Test
    fun `test GIVEN a url outside the server origin WHEN creating the cookie header THEN no cookie is returned`() {
        assertNull(serverCookieHeader("https://example.com/a.png", serverUrl, token))
        assertNull(serverCookieHeader("http://artemis.example.org/a.png", serverUrl, token))
        assertNull(serverCookieHeader("https://artemis.example.org:8443/a.png", serverUrl, token))
        assertNull(serverCookieHeader("https://artemis.example.org.example.com/a.png", serverUrl, token))
        assertNull(serverCookieHeader("https://artemis.example.org@example.com/a.png", serverUrl, token))
    }

    @Test
    fun `test GIVEN invalid input WHEN creating the cookie header THEN no cookie is returned`() {
        assertNull(serverCookieHeader("https://artemis.example.org/a.png", serverUrl, ""))
        assertNull(serverCookieHeader("https://artemis.example.org/a.png", "", token))
        assertNull(serverCookieHeader("not a url", serverUrl, token))
        assertNull(serverCookieHeader("file:///a.png", serverUrl, token))
    }

    @Test
    fun `test GIVEN a file url on the server WHEN resolving the file url THEN the canonical url is returned`() {
        assertEquals(
            "https://artemis.example.org/api/core/files/attachments/a.pdf",
            serverFileUrl("https://artemis.example.org/api/core/files/attachments/a.pdf", serverUrl).toString()
        )
        assertEquals(
            "https://example.org/artemis/api/core/files/a.zip",
            serverFileUrl("https://example.org/artemis/api/core/files/a.zip", "https://example.org/artemis").toString()
        )
    }

    @Test
    fun `test GIVEN a url outside the server file endpoint WHEN resolving the file url THEN null is returned`() {
        assertNull(serverFileUrl("https://artemis.example.org/api/core/other/a.pdf", serverUrl))
        assertNull(serverFileUrl("https://artemis.example.org/api/core/files/../../other/a.pdf", serverUrl))
        assertNull(serverFileUrl("https://artemis.example.org/api/core/files/%2e%2e/%2e%2e/other", serverUrl))
        assertNull(serverFileUrl("https://artemis.example.org/api/core/filesother/a.pdf", serverUrl))
        assertNull(serverFileUrl("https://example.com/api/core/files/a.pdf", serverUrl))
        assertNull(serverFileUrl("https://artemis.example.org/api/core/files/a.pdf", ""))
    }

    @Test
    fun `test GIVEN a redirect to another origin WHEN following it THEN the cookie is only sent to the initial origin`() {
        server.enqueue(redirectTo(otherServer.url("/target").toString()))
        otherServer.enqueue(MockResponse.Builder().code(200).build())

        assertEquals(200, execute(server.url("/start").toString()))

        assertEquals("jwt=token", takeRequest(server).headers["Cookie"])
        assertNull(takeRequest(otherServer).headers["Cookie"])
    }

    @Test
    fun `test GIVEN a redirect within the same origin WHEN following it THEN the cookie is kept`() {
        server.enqueue(redirectTo(server.url("/target").toString()))
        server.enqueue(MockResponse.Builder().code(200).build())

        assertEquals(200, execute(server.url("/start").toString()))

        assertEquals("jwt=token", takeRequest(server).headers["Cookie"])
        assertEquals("jwt=token", takeRequest(server).headers["Cookie"])
    }

    @Test
    fun `test GIVEN redirects via another origin back to the initial origin WHEN following them THEN the cookie is never attached again`() {
        server.enqueue(redirectTo(otherServer.url("/via").toString()))
        otherServer.enqueue(redirectTo(server.url("/target").toString()))
        server.enqueue(MockResponse.Builder().code(200).build())

        assertEquals(200, execute(server.url("/start").toString()))

        assertEquals("jwt=token", takeRequest(server).headers["Cookie"])
        assertNull(takeRequest(otherServer).headers["Cookie"])
        // The call returned to the server origin, but it has left it once: the policy is sticky.
        val returned = takeRequest(server)
        assertEquals("/target", returned.url.encodedPath)
        assertNull(returned.headers["Cookie"])
    }

    @Test
    fun `test GIVEN a request without a cookie WHEN following a redirect THEN no cookie is invented`() {
        server.enqueue(redirectTo(server.url("/target").toString()))
        server.enqueue(MockResponse.Builder().code(200).build())

        assertEquals(200, execute(server.url("/start").toString(), cookie = null))

        assertNull(takeRequest(server).headers["Cookie"])
        assertNull(takeRequest(server).headers["Cookie"])
    }

    @Test
    fun `test GIVEN urls that look like the server but are not WHEN creating the cookie header THEN no cookie is returned`() {
        // user-info, trailing dot, IDN / non-ASCII hosts, backslashes and look-alike hosts fail closed
        listOf(
            "https://artemis.example.org@evil.example.com/a.png",
            "https://artemis.example.org:443@evil.example.com/a.png",
            "https://artemis.example.org.@evil.example.com/a.png",
            "https://evil.example.com\\@artemis.example.org/a.png",
            "https://artemis.example.org\\@evil.example.com/a.png",
            "https://artemis.example.org./a.png",
            "https://artemis.example.org..evil.com/a.png",
            "https://artemis.exämple.org/a.png",
            "https://xn--artemis.example.org/a.png",
            "https://\u0430rtemis.example.org/a.png",
            "https://artemis.example.org%2eevil.com/a.png",
        ).forEach { url ->
            assertNull(url, serverCookieHeader(url, serverUrl, token))
        }
    }

    @Test
    fun `test GIVEN an idn or trailing dot server url WHEN creating the cookie header THEN it fails closed`() {
        assertNull(serverCookieHeader("https://artemis.example.org/a.png", "https://artemis.example.org./", token))
        assertNull(serverCookieHeader("https://bücher.example/a.png", "https://bücher.example/", token))
        assertNull(serverCookieHeader("https://xn--bcher-kva.example/a.png", "https://bücher.example/", token))
    }

    @Test
    fun `test GIVEN spelling variants of the server origin WHEN creating the cookie header THEN the cookie is returned`() {
        assertEquals("jwt=token", serverCookieHeader("HTTPS://Artemis.Example.ORG/a.png", serverUrl, token))
        assertEquals("jwt=token", serverCookieHeader("https://artemis.example.org:443/a.png", serverUrl, token))
        assertEquals("jwt=token", serverCookieHeader("http://artemis.example.org:80/a.png", "http://artemis.example.org", token))
    }

    @Test
    fun `test GIVEN the provider WHEN creating image requests THEN only server urls carry the cookie`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val provider = BaseImageProviderImpl()

        fun cookie(url: String, token: String? = this.token) =
            provider.createImageRequest(context, url, serverUrl, token).httpHeaders["Cookie"]

        assertEquals("jwt=token", cookie("https://artemis.example.org/api/core/files/a.png"))
        assertNull(cookie("https://evil.example.com/x.png"))
        assertNull(cookie("https://artemis.example.org@evil.example.com/x.png"))
        assertNull(cookie("https://artemis.example.org/api/core/files/a.png", token = null))
    }

    private fun takeRequest(mockServer: MockWebServer): RecordedRequest =
        requireNotNull(mockServer.takeRequest(5, TimeUnit.SECONDS)) { "No request within 5 seconds" }

    private fun redirectTo(location: String): MockResponse =
        MockResponse.Builder()
            .code(302)
            .addHeader("Location", location)
            .build()

    private fun execute(url: String, cookie: String? = "jwt=$token"): Int {
        val client = OkHttpClient.Builder()
            .restrictCookieToInitialOrigin()
            .build()
        val request = Request.Builder()
            .url(url)
            .apply { cookie?.let { header("Cookie", it) } }
            .build()
        return client.newCall(request).execute().use { it.code }
    }
}
