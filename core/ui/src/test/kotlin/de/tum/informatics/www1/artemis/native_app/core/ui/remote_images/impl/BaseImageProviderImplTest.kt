package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl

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

/**
 * End-to-end smoke test: proves the Coil loaders returned by
 * [BaseImageProviderImpl] carry the shared auth-cookie interceptor and
 * the no-redirect policy for both the Coil2 and Coil3 variants.
 *
 * Wiring correctness of the policy itself (strip-first, redirect refusal,
 * loopback carve-out) is covered by `AuthCookieInterceptorTest` and
 * `AuthCookieUtilTest`.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class BaseImageProviderImplTest {

    private val authToken = "signed.jwt.value"

    private lateinit var allowedServer: MockWebServer
    private lateinit var foreignServer: MockWebServer

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()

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

    @Test
    fun `coil3 loader attaches cookie on same origin`() {
        val provider = BaseImageProviderImpl()
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val loader = provider.createCoil3ImageLoader(ctx, authToken, serverUrl)
        allowedServer.enqueue(pngResponse())

        runBlocking {
            loader.execute(provider.createImageRequest(ctx, "$serverUrl/pixel.png"))
        }

        val sent = allowedServer.takeRequest()
        assertEquals("jwt=$authToken", sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `coil3 loader omits cookie on foreign host`() {
        val provider = BaseImageProviderImpl()
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val loader = provider.createCoil3ImageLoader(ctx, authToken, serverUrl)
        foreignServer.enqueue(pngResponse())

        runBlocking {
            loader.execute(provider.createImageRequest(ctx, foreignServer.url("/pixel.png").toString()))
        }

        val sent = foreignServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `coil3 loader refuses to follow cross host redirect`() {
        val provider = BaseImageProviderImpl()
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val loader = provider.createCoil3ImageLoader(ctx, authToken, serverUrl)
        allowedServer.enqueue(
            MockResponse().setResponseCode(302)
                .addHeader("Location", foreignServer.url("/pixel.png").toString())
        )

        runBlocking {
            loader.execute(provider.createImageRequest(ctx, "$serverUrl/redirect"))
        }

        assertEquals(0, foreignServer.requestCount)
    }

    @Test
    fun `coil2 loader attaches cookie on same origin`() {
        val provider = BaseImageProviderImpl()
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val loader = provider.createCoil2ImageLoader(ctx, authToken, serverUrl)
        allowedServer.enqueue(pngResponse())

        runBlocking {
            loader.execute(
                coil.request.ImageRequest.Builder(ctx).data("$serverUrl/pixel.png").build()
            )
        }

        val sent = allowedServer.takeRequest()
        assertEquals("jwt=$authToken", sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `coil2 loader omits cookie on foreign host`() {
        val provider = BaseImageProviderImpl()
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val loader = provider.createCoil2ImageLoader(ctx, authToken, serverUrl)
        foreignServer.enqueue(pngResponse())

        runBlocking {
            loader.execute(
                coil.request.ImageRequest.Builder(ctx)
                    .data(foreignServer.url("/pixel.png").toString())
                    .build()
            )
        }

        val sent = foreignServer.takeRequest()
        assertNull(sent.getHeader(HttpHeaders.Cookie))
    }

    @Test
    fun `coil2 loader refuses to follow cross host redirect`() {
        val provider = BaseImageProviderImpl()
        val serverUrl = allowedServer.url("/").toString().trimEnd('/')
        val loader = provider.createCoil2ImageLoader(ctx, authToken, serverUrl)
        allowedServer.enqueue(
            MockResponse().setResponseCode(302)
                .addHeader("Location", foreignServer.url("/pixel.png").toString())
        )

        runBlocking {
            loader.execute(
                coil.request.ImageRequest.Builder(ctx).data("$serverUrl/redirect").build()
            )
        }

        assertEquals(0, foreignServer.requestCount)
    }

    private fun pngResponse(): MockResponse =
        MockResponse()
            .setHeader("Content-Type", "image/png")
            .setBody(
                okio.Buffer().apply {
                    write(
                        byteArrayOf(
                            0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
                            0x00, 0x00, 0x00, 0x0D, 0x49, 0x48, 0x44, 0x52,
                            0x00, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x01,
                            0x08, 0x06, 0x00, 0x00, 0x00, 0x1F, 0x15, 0xC4.toByte(), 0x89.toByte(),
                            0x00, 0x00, 0x00, 0x0A, 0x49, 0x44, 0x41, 0x54,
                            0x78, 0x9C.toByte(), 0x63, 0x00, 0x01, 0x00, 0x00, 0x05, 0x00, 0x01,
                            0x0D, 0x0A, 0x2D, 0xB4.toByte(),
                            0x00, 0x00, 0x00, 0x00, 0x49, 0x45, 0x4E, 0x44, 0xAE.toByte(), 0x42, 0x60, 0x82.toByte()
                        )
                    )
                }
            )
}
