package de.tum.informatics.www1.artemis.native_app.core.ui.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.ImageShareFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
class ImageShareFilesTest {

    @Test
    fun `file names keep the display name and get a png extension`() {
        assertEquals("diagram.png", ImageShareFiles.fileName("diagram.jpg"))
        assertEquals("Übung 1.png", ImageShareFiles.fileName("Übung 1.jpeg"))
        assertEquals("archive.tar.png", ImageShareFiles.fileName("archive.tar.gz"))
        assertEquals("screenshot.png", ImageShareFiles.fileName("screenshot"))
    }

    @Test
    fun `path segments, leading dots and reserved characters are removed`() {
        assertEquals("passwd.png", ImageShareFiles.fileName("../../etc/passwd"))
        assertEquals("secret.png", ImageShareFiles.fileName("..\\..\\secret.jpg"))
        assertEquals("a_b_c.png", ImageShareFiles.fileName("a:b*c.jpg"))
        assertEquals("ab.png", ImageShareFiles.fileName("a\u0000\nb.jpg"))
        for (name in listOf("..", ".", "...png", ".jpg", "")) {
            val sanitized = ImageShareFiles.fileName(name)
            assertFalse(name, sanitized.startsWith("."))
            assertEquals(name, "image.png", sanitized)
        }
    }

    @Test
    fun `overlong names are truncated to fit the file system name limit in bytes`() {
        assertEquals(200 + ".png".length, ImageShareFiles.fileName("x".repeat(500) + ".jpg").length)
        assertEquals("x".repeat(199) + ".png", ImageShareFiles.fileName("x".repeat(199) + ". tail.jpg"))
        val cjk = ImageShareFiles.fileName("图".repeat(150) + ".jpg")
        assertTrue(cjk.toByteArray(Charsets.UTF_8).size <= 255)
        assertEquals("图".repeat(66) + ".png", cjk)
        val emoji = ImageShareFiles.fileName("😀".repeat(80) + ".jpg")
        assertTrue(emoji.toByteArray(Charsets.UTF_8).size <= 255)
        assertFalse(emoji.removeSuffix(".png").last().isHighSurrogate())
    }

    @Test
    fun `every write creates its own decodable file and stale directories are removed`() {
        val cache = Files.createTempDirectory("image-share-test").toFile()
        try {
            val bitmap = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            val t0 = 1_000_000_000_000L

            val first = ImageShareFiles.write(cache, "diagram.jpg", bitmap, now = t0)
            val second = ImageShareFiles.write(cache, "diagram.jpg", bitmap, now = t0 + 1)

            assertNotEquals(first, second)
            for (file in listOf(first, second)) {
                assertEquals("diagram.png", file.name)
                assertTrue(file.canonicalPath.startsWith(File(cache, ImageShareFiles.SHARE_DIRECTORY).canonicalPath + File.separator))
                val decoded = BitmapFactory.decodeFile(file.path)
                assertNotNull(decoded)
                assertEquals(4, decoded.width)
                assertEquals(3, decoded.height)
            }

            val third = ImageShareFiles.write(cache, "other.png", bitmap, now = t0 + 25L * 60 * 60 * 1000)

            assertFalse(first.exists())
            assertFalse(second.exists())
            assertTrue(third.exists())
        } finally {
            cache.deleteRecursively()
        }
    }

    @Test
    fun `a failed write leaves no share directory behind`() {
        val cache = Files.createTempDirectory("image-share-failure-test").toFile()
        try {
            val recycled = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888).apply { recycle() }

            val result = runCatching { ImageShareFiles.write(cache, "diagram.jpg", recycled) }

            assertTrue(result.isFailure)
            assertEquals(emptyList<File>(), File(cache, ImageShareFiles.SHARE_DIRECTORY).listFiles().orEmpty().toList())
        } finally {
            cache.deleteRecursively()
        }
    }
}
