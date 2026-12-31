package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload

import android.content.ContentResolver
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Base64
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/**
 * A file that another app shares, whose stated name and type may be anything.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
// The other mode does not detect the format of an image.
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SharedFileReaderTest {

    private val uri = Uri.parse("content://other.app/shared/5")

    private val resolver = mockk<ContentResolver>()

    private fun provider(bytes: ByteArray, name: String, type: String) {
        every { resolver.openInputStream(uri) } answers { ByteArrayInputStream(bytes) }
        every { resolver.getType(uri) } returns type
        every { resolver.query(uri, null, null, null, null) } answers {
            MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME)).apply { addRow(arrayOf(name)) }
        }
    }

    @Test
    fun `a pdf is detected from its content whatever its name or type`() {
        val cases = mapOf(
            "Report (final).pdf" to "application/pdf",
            "Report (final).png" to "image/png",
            "Report (final)" to "application/octet-stream"
        )
        cases.forEach { (name, type) ->
            provider(PDF, name, type)

            val content = SharedFileReader.read(resolver, uri)

            assertEquals(name, "Report-final.pdf", content.fileName)
            assertArrayEquals(name, PDF, content.bytes)
        }
    }

    @Test
    fun `an image is detected from its content whatever its name or type`() {
        val images = mapOf(
            "png" to compressed(Bitmap.CompressFormat.PNG),
            "jpg" to compressed(Bitmap.CompressFormat.JPEG),
            "gif" to GIF
        )
        images.forEach { (extension, bytes) ->
            provider(bytes, "Document.pdf", "application/pdf")

            assertEquals(extension, "Document.$extension", SharedFileReader.read(resolver, uri).fileName)
        }
    }

    @Test
    fun `content that is neither an image nor a pdf is rejected`() {
        val samples = mapOf(
            "zip" to byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "archive.txt".toByteArray(),
            "docx" to byteArrayOf(0x50, 0x4B, 0x03, 0x04) + "[Content_Types].xml".toByteArray(),
            "plain text" to "Some notes".toByteArray(),
            "svg" to "<svg xmlns='http://www.w3.org/2000/svg'/>".toByteArray(),
            "html" to "<!DOCTYPE html><html><body>%PDF-</body></html>".toByteArray(),
            "pdf marker not at the start" to " %PDF-1.7".toByteArray(),
            "empty" to ByteArray(0)
        )
        samples.forEach { (case, bytes) ->
            provider(bytes, "file.pdf", "application/pdf")

            assertThrows(case, UnsupportedSharedFileException::class.java) { SharedFileReader.read(resolver, uri) }
        }
    }

    @Test
    fun `an image is opened once and uploaded with the checked bytes`() {
        val png = compressed(Bitmap.CompressFormat.PNG)
        provider(png, "photo.png", "image/png")

        val content = SharedFileReader.read(resolver, uri)

        assertArrayEquals(png, content.bytes)
        verify(exactly = 1) { resolver.openInputStream(uri) }
    }

    @Test
    fun `content above 5 MiB is rejected`() {
        provider(PDF + ByteArray(5 * 1024 * 1024), "large.pdf", "application/pdf")

        assertThrows(UploadContentTooLargeException::class.java) { SharedFileReader.read(resolver, uri) }
    }

    @Test
    fun `a uri that cannot be opened fails`() {
        every { resolver.query(uri, null, null, null, null) } returns null
        val failures = listOf(SecurityException("no grant"), FileNotFoundException("gone"))
        failures.forEach { failure ->
            every { resolver.openInputStream(uri) } throws failure

            assertThrows(failure.javaClass) { SharedFileReader.read(resolver, uri) }
        }

        every { resolver.openInputStream(uri) } returns null
        val unavailable = assertThrows(IOException::class.java) { SharedFileReader.read(resolver, uri) }
        assertEquals(IOException::class.java, unavailable.javaClass)
    }

    private fun compressed(format: Bitmap.CompressFormat): ByteArray {
        val bitmap = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        bitmap.compress(format, 100, output)
        return output.toByteArray()
    }

    private companion object {
        val PDF: ByteArray = "%PDF-1.4\n1 0 obj << /Type /Catalog >> endobj\ntrailer << /Root 1 0 R >>\n%%EOF\n".toByteArray()

        /**
         * A picture of one pixel.
         */
        val GIF: ByteArray = Base64.getDecoder().decode("R0lGODlhAQABAIAAAP///wAAACH5BAEAAAAALAAAAAABAAEAAAICRAEAOw==")
    }
}
