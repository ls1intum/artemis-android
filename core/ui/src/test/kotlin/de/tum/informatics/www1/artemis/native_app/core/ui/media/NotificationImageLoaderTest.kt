package de.tum.informatics.www1.artemis.native_app.core.ui.media

import android.graphics.Bitmap
import android.graphics.Color
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationImageLoaderTest {

    private val serverUrl = "https://artemis.example.org/"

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
    fun `files of the server are resolved`() {
        assertEquals(
            "https://artemis.example.org/api/core/files/markdown/a.png",
            NotificationImageLoader.resolve("/api/core/files/markdown/a.png", serverUrl)
        )
        assertEquals(
            "https://artemis.example.org/api/core/files/markdown/a.png",
            NotificationImageLoader.resolve("https://artemis.example.org/api/core/files/markdown/a.png", serverUrl)
        )
        // An encoded name of a file stays as it is.
        assertEquals(
            "https://artemis.example.org/api/core/files/markdown/my%20file.png",
            NotificationImageLoader.resolve("/api/core/files/markdown/my%20file.png", serverUrl)
        )
    }

    @Test
    fun `the icon of a course is a path below the files of the server`() {
        assertEquals(
            "https://artemis.example.org/api/core/files/courses/3/icons/icon.png",
            NotificationImageLoader.resolve("courses/3/icons/icon.png", serverUrl)
        )
        assertEquals(
            "https://artemis.example.org/api/core/files/courses/3/icons/icon.png",
            NotificationImageLoader.resolve("api/core/files/courses/3/icons/icon.png", serverUrl)
        )
    }

    @Test
    fun `images of other sites and other paths are not loaded`() {
        listOf(
            "https://example.com/api/core/files/a.png",
            "http://artemis.example.org/api/core/files/a.png",
            "https://artemis.example.org:8443/api/core/files/a.png",
            "//example.com/api/core/files/a.png",
            "https://artemis.example.org@example.com/api/core/files/a.png",
            "data:image/png;base64,AAAA",
            "javascript:alert(1)",
            "/api/core/courses/3",
            "/api/core/files/../courses/3",
            "../courses/3/icons/icon.png",
            "courses/3/../../../admin",
            "courses%2F..%2F..%2Fcourses",
            "?file=a.png",
            "/api/core/files/markdown/../../courses",
            "/api/core/files/markdown%2F..%2F..%2Fcourses",
            "/api/core/files/markdown%5Ca.png",
            "/api/core/files\\markdown\\a.png",
            "",
            "   "
        ).forEach { raw ->
            assertNull(NotificationImageLoader.resolve(raw, serverUrl), raw)
        }
    }

    @Test
    fun `an image is loaded with the cookie and scaled down`() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().write(png(2048, 1024))).build())
        val url = server.url("/api/core/files/a.png").toString()

        val bitmap = assertNotNull(NotificationImageLoader.load(url, server.url("/").toString(), "token"))

        assertEquals(1024, bitmap.width)
        assertEquals(512, bitmap.height)
        assertEquals("jwt=token", server.takeRequest().headers["Cookie"])
    }

    @Test
    fun `a redirect on the server is followed`() = runTest {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/api/core/files/b.png").build())
        server.enqueue(MockResponse.Builder().body(Buffer().write(png(10, 10))).build())

        val bitmap = NotificationImageLoader.load(server.url("/api/core/files/a.png").toString(), server.url("/").toString(), "token")

        assertNotNull(bitmap)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `a redirect to another site is not followed`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(302).addHeader("Location", otherServer.url("/a.png").toString()).build()
        )
        otherServer.enqueue(MockResponse.Builder().body(Buffer().write(png(10, 10))).build())

        assertNull(NotificationImageLoader.load(server.url("/api/core/files/a.png").toString(), server.url("/").toString(), "token"))
        assertEquals(0, otherServer.requestCount)
    }

    @Test
    fun `redirects share the time of the download`() = runTest {
        repeat(3) {
            server.enqueue(
                MockResponse.Builder().code(302).addHeader("Location", "/api/core/files/a.png").headersDelay(400, TimeUnit.MILLISECONDS).build()
            )
        }
        server.enqueue(MockResponse.Builder().body(Buffer().write(png(10, 10))).build())

        val started = System.nanoTime()
        val bitmap = NotificationImageLoader.load(
            server.url("/api/core/files/a.png").toString(),
            server.url("/").toString(),
            "token",
            timeoutMillis = 1_000
        )

        // Each request alone is shorter than the timeout, all of them together are not.
        assertNull(bitmap)
        assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started) < 1_500)
    }

    @Test
    fun `a redirect on the server outside its files is never requested`() = runTest {
        listOf("/api/core/courses/3", "/api/core/files/..%2F..%2Fcourses", "/api/core/files/a/../../courses").forEach { location ->
            server.enqueue(MockResponse.Builder().code(302).addHeader("Location", location).build())
        }
        server.enqueue(MockResponse.Builder().body(Buffer().write(png(10, 10))).build())
        val url = server.url("/api/core/files/a.png").toString()

        repeat(3) { assertNull(NotificationImageLoader.load(url, server.url("/").toString(), "token")) }
        // Only the three requests of the files, none of the targets of the redirects.
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `an address outside the files of the server is never requested`() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().write(png(10, 10))).build())

        assertNull(NotificationImageLoader.load(server.url("/api/core/courses/3").toString(), server.url("/").toString(), "token"))
        assertNull(NotificationImageLoader.loadPdfBytes(server.url("/api/core/courses/3").toString(), server.url("/").toString(), "token"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `an image larger than the limit of a pdf is still loaded`() = runTest {
        // A valid image padded to 3 MiB, between the limit of a pdf and the one of an image.
        val padded = png(10, 10) + ByteArray(3 * 1024 * 1024)
        server.enqueue(MockResponse.Builder().body(Buffer().write(padded)).build())

        assertNotNull(NotificationImageLoader.load(server.url("/api/core/files/a.png").toString(), server.url("/").toString(), "token"))
    }

    @Test
    fun `a pdf is loaded with the cookie through a redirect on the files`() = runTest {
        server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/api/core/files/b.pdf").build())
        server.enqueue(MockResponse.Builder().body(Buffer().write(PDF)).build())

        val bytes = NotificationImageLoader.loadPdfBytes(server.url("/api/core/files/a.pdf").toString(), server.url("/").toString(), "token")

        assertContentEquals(PDF, bytes)
        assertEquals("jwt=token", server.takeRequest().headers["Cookie"])
    }

    @Test
    fun `a file that is no pdf is not loaded as one`() = runTest {
        listOf("no pdf".toByteArray(), png(10, 10), " %PDF-1.7".toByteArray(), "%PDF".toByteArray(), ByteArray(0)).forEach { body ->
            server.enqueue(MockResponse.Builder().body(Buffer().write(body)).build())
            assertNull(NotificationImageLoader.loadPdfBytes(server.url("/api/core/files/a.pdf").toString(), server.url("/").toString(), "token"))
        }
    }

    @Test
    fun `a pdf larger than its limit is not loaded`() = runTest {
        val limit = NotificationImageLoader.MAX_PDF_BYTES
        val atLimit = PDF + ByteArray((limit - PDF.size).toInt())
        val large = PDF + ByteArray((limit + 1 - PDF.size).toInt())
        server.enqueue(MockResponse.Builder().body(Buffer().write(atLimit)).build())
        // Once with its length announced, once without.
        server.enqueue(MockResponse.Builder().body(Buffer().write(large)).build())
        server.enqueue(MockResponse.Builder().chunkedBody(Buffer().write(large), 64 * 1024).build())
        val url = server.url("/api/core/files/a.pdf").toString()

        assertEquals(limit, NotificationImageLoader.loadPdfBytes(url, server.url("/").toString(), "token")?.size?.toLong())
        assertNull(NotificationImageLoader.loadPdfBytes(url, server.url("/").toString(), "token"))
        assertNull(NotificationImageLoader.loadPdfBytes(url, server.url("/").toString(), "token"))
        assertEquals(2L * 1024 * 1024, limit)
    }

    @Test
    fun `too many redirects are not followed`() = runTest {
        repeat(5) { server.enqueue(MockResponse.Builder().code(302).addHeader("Location", "/api/core/files/a.png").build()) }

        assertNull(NotificationImageLoader.load(server.url("/api/core/files/a.png").toString(), server.url("/").toString(), "token"))
        assertEquals(4, server.requestCount)
    }

    @Test
    fun `a file larger than the limit is not loaded`() = runTest {
        val large = ByteArray((NotificationImageLoader.MAX_BYTES + 1).toInt())
        // Once with its length announced, once without.
        server.enqueue(MockResponse.Builder().body(Buffer().write(large)).build())
        server.enqueue(MockResponse.Builder().chunkedBody(Buffer().write(large), 64 * 1024).build())
        val url = server.url("/api/core/files/a.png").toString()

        assertNull(NotificationImageLoader.load(url, server.url("/").toString(), "token"))
        assertNull(NotificationImageLoader.load(url, server.url("/").toString(), "token"))
    }

    @Test
    fun `a failed request or a file that is no image gives no image`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())
        server.enqueue(MockResponse.Builder().body("no image").build())
        val url = server.url("/api/core/files/a.png").toString()

        assertNull(NotificationImageLoader.load(url, server.url("/").toString(), "token"))
        assertNull(NotificationImageLoader.load(url, server.url("/").toString(), "token"))
    }

    @Test
    fun `an image is turned as its metadata says`() = runTest {
        val url = server.url("/api/core/files/a.jpg").toString()
        // The corner that shows the red upper left corner of the stored image, and whether the sides are swapped.
        val expected = mapOf(
            1 to Triple(false, false, false),
            2 to Triple(true, false, false),
            3 to Triple(true, true, false),
            4 to Triple(false, true, false),
            5 to Triple(false, false, true),
            6 to Triple(true, false, true),
            7 to Triple(true, true, true),
            8 to Triple(false, true, true)
        )

        expected.forEach { (orientation, corner) ->
            val (isRight, isBottom, isSwapped) = corner
            server.enqueue(MockResponse.Builder().body(Buffer().write(jpeg(orientation))).build())

            val bitmap = assertNotNull(NotificationImageLoader.load(url, server.url("/").toString(), "token"))

            assertEquals(if (isSwapped) 32 to 64 else 64 to 32, bitmap.width to bitmap.height, "Orientation $orientation")
            val red = listOf(false, true).flatMap { right -> listOf(false, true).map { bottom -> right to bottom } }
                .filter { (right, bottom) ->
                    val x = bitmap.width * (if (right) 3 else 1) / 4
                    val y = bitmap.height * (if (bottom) 3 else 1) / 4
                    Color.blue(bitmap.getPixel(x, y)) < 128
                }
            assertEquals(listOf(isRight to isBottom), red, "Orientation $orientation")
        }
    }

    /**
     * A white image with a red upper left quarter, whose metadata has the orientation.
     */
    private fun jpeg(orientation: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(64, 32, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        for (x in 0 until 32) for (y in 0 until 16) bitmap.setPixel(x, y, Color.RED)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
        val image = out.toByteArray()
        // A big endian TIFF header and a directory with the orientation as its only entry.
        val exif = "Exif".toByteArray() + byteArrayOf(0, 0) + "MM".toByteArray() +
                byteArrayOf(0, 42, 0, 0, 0, 8, 0, 1, 1, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0, 0, 0, 0, 0)
        val segment = byteArrayOf(0xFF.toByte(), 0xE1.toByte(), 0, (exif.size + 2).toByte()) + exif
        // Right after the start marker of the image.
        return image.copyOfRange(0, 2) + segment + image.copyOfRange(2, image.size)
    }

    private companion object {
        val PDF = "%PDF-1.7\n%%EOF\n".toByteArray()
    }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }
}
