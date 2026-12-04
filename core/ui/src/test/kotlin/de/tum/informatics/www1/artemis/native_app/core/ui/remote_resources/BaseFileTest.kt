package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Proves that [BaseFile.performDownload] carries the shared cookie
 * policy. The MediaStore write path itself is exercised by the manual
 * end-to-end run described in the fix PR body; Robolectric does not
 * shim `MediaStore.Downloads.EXTERNAL_CONTENT_URI`, so here we assert
 * on the HTTP request sent out of OkHttp.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class BaseFileTest {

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

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

    private class SpyFile(
        authToken: String,
        filename: String,
        url: String,
        serverUrl: String,
    ) : BaseFile(authToken, filename, url, serverUrl) {
        override fun share(context: Context, file: File) {}
    }

    @Test
    fun `same origin download sends the jwt cookie`() {
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val file = SpyFile(authToken, "x.pdf", "$serverUrl/x.pdf", serverUrl)
        allowedServer.enqueue(MockResponse().setBody("content"))

        runBlocking { file.performDownload(ctx) }

        val sent = allowedServer.takeRequest()
        assertEquals("jwt=$authToken", sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `foreign host download omits the jwt cookie`() {
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val foreignTarget = foreignServer.url("/x.pdf").toString()
        val file = SpyFile(authToken, "x.pdf", foreignTarget, serverUrl)
        foreignServer.enqueue(MockResponse().setBody("content"))

        runBlocking { file.performDownload(ctx) }

        val sent = foreignServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `cross host redirect from same origin is not followed`() {
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val foreignTarget = foreignServer.url("/x.pdf").toString()
        val file = SpyFile(authToken, "x.pdf", "$serverUrl/redirect", serverUrl)
        allowedServer.enqueue(
            MockResponse().setResponseCode(302).addHeader("Location", foreignTarget)
        )

        runBlocking { file.performDownload(ctx) }

        assertEquals(0, foreignServer.requestCount)
    }
}
