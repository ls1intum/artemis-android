package de.tum.informatics.www1.artemis.native_app.core.ui.media

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfShareFiles
import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34])
@Category(UnitTest::class)
class PdfShareFilesTest {
    @Test fun plainNamesKeepTheirDisplayNameAndGetPdfSuffix() {
        assertEquals("Lecture 3.pdf", PdfShareFiles.sanitizeFileName("Lecture 3"))
        assertEquals("Lecture 3.pdf", PdfShareFiles.sanitizeFileName("Lecture 3.pdf"))
        assertEquals("Lecture 3.pdf", PdfShareFiles.sanitizeFileName("Lecture 3.PDF"))
        assertEquals("Folien (Teil 1).pdf", PdfShareFiles.sanitizeFileName("Folien (Teil 1)"))
    }

    @Test fun pathTraversalAndSeparatorsAreRemoved() {
        for (name in listOf("../../etc/passwd", "..\\..\\secret.pdf", "/abs/path/x.pdf", "a/../../b.pdf", "..", "../", ".", "...pdf")) {
            val sanitized = PdfShareFiles.sanitizeFileName(name)
            assertFalse(name, sanitized.contains('/') || sanitized.contains('\\'))
            assertFalse(name, sanitized.startsWith("."))
            assertTrue(name, sanitized.endsWith(".pdf"))
        }
        assertEquals("passwd.pdf", PdfShareFiles.sanitizeFileName("../../etc/passwd"))
        assertEquals("secret.pdf", PdfShareFiles.sanitizeFileName("..\\..\\secret.pdf"))
        assertEquals("b.pdf", PdfShareFiles.sanitizeFileName("a/../../b.pdf"))
        assertEquals("document.pdf", PdfShareFiles.sanitizeFileName(".."))
    }

    @Test fun controlAndFormattingCharactersAndReservedCharactersAreStripped() {
        assertEquals("ab.pdf", PdfShareFiles.sanitizeFileName("a\u0000\n\tb"))
        assertEquals("abpdf.pdf", PdfShareFiles.sanitizeFileName("ab‮pdf"))
        assertEquals("a_b_c.pdf", PdfShareFiles.sanitizeFileName("a:b*c"))
    }

    @Test fun emptyOrBlankNamesFallBackToDocument() {
        assertEquals("document.pdf", PdfShareFiles.sanitizeFileName(""))
        assertEquals("document.pdf", PdfShareFiles.sanitizeFileName("   "))
        assertEquals("document.pdf", PdfShareFiles.sanitizeFileName(".pdf"))
    }

    @Test fun overlongNamesAreTruncatedWithoutSplittingSurrogates() {
        val long = PdfShareFiles.sanitizeFileName("x".repeat(500) + ".pdf")
        assertEquals("x".repeat(200) + ".pdf", long)
        val emoji = PdfShareFiles.sanitizeFileName("😀".repeat(200))
        assertEquals("😀".repeat(50) + ".pdf", emoji)
        assertWellFormedAndShort(emoji)
    }

    @Test fun overlongNamesAreTruncatedByUtf8Bytes() {
        // A CJK character takes 3 bytes, so 100 of them already exceed the 255 byte limit of a file name.
        for (count in listOf(100, 300)) {
            val cjk = PdfShareFiles.sanitizeFileName("講".repeat(count))
            assertEquals("講".repeat(66) + ".pdf", cjk)
            assertWellFormedAndShort(cjk)
        }
        val combining = PdfShareFiles.sanitizeFileName("e\u0301".repeat(100))
        assertWellFormedAndShort(combining)
        assertTrue(combining.removeSuffix(".pdf").utf8Size() <= 200)
    }

    @Test fun truncationDoesNotLeaveATrailingDotOrBlank() {
        assertEquals("a".repeat(199) + ".pdf", PdfShareFiles.sanitizeFileName("a".repeat(199) + ". " + "講".repeat(10)))
        assertEquals("a".repeat(199) + ".pdf", PdfShareFiles.sanitizeFileName("a".repeat(199) + " " + "講".repeat(10)))
        // 200 chars but 204 bytes, so only the byte limit cuts it.
        assertEquals("a".repeat(197) + ".pdf", PdfShareFiles.sanitizeFileName("a".repeat(197) + "." + "講".repeat(2)))
    }

    @Test fun unpairedSurrogatesAreReplaced() {
        // An unpaired surrogate cannot be encoded as UTF-8 and would be written to disk with a different byte length.
        assertEquals("a_b_c.pdf", PdfShareFiles.sanitizeFileName("a\uD800b\uDC00c"))
        assertEquals("a_.pdf", PdfShareFiles.sanitizeFileName("a\uD83D"))
        assertEquals("a_b.pdf", PdfShareFiles.sanitizeFileName("a\uDC00b"))
        assertEquals("__.pdf", PdfShareFiles.sanitizeFileName("\uDC00\uD800"))
        val many = PdfShareFiles.sanitizeFileName("\uD800".repeat(300))
        assertEquals("_".repeat(200) + ".pdf", many)
        assertWellFormedAndShort(many)
    }

    @Test fun preparedCopyIsNamedAfterDocumentInsideShareDirectoryAndStaleCopiesAreRemoved() {
        val cache = Files.createTempDirectory("pdf-share-test").toFile()
        try {
            val source = File(cache, "a".repeat(64) + ".pdf").apply { writeText("PDF-A") }
            val other = File(cache, "b".repeat(64) + ".pdf").apply { writeText("PDF-B") }
            val t0 = 1_000_000_000_000L
            val first = PdfShareFiles.prepare(cache, source, "../Lecture 3.pdf", now = t0)
            assertEquals("Lecture 3.pdf", first.name)
            assertEquals("PDF-A", first.readText())
            assertTrue(first.canonicalPath.startsWith(File(cache, PdfShareFiles.SHARE_DIRECTORY).canonicalPath + File.separator))
            // The same display name for another document does not collide.
            val second = PdfShareFiles.prepare(cache, other, "Lecture 3", now = t0 + 1)
            assertEquals("PDF-B", second.readText())
            assertEquals("PDF-A", first.readText())
            // After the retention period the stale copies are cleaned up on the next share.
            val third = PdfShareFiles.prepare(cache, other, "Other", now = t0 + 25L * 60 * 60 * 1000)
            assertFalse(first.exists())
            assertFalse(second.exists())
            assertTrue(third.exists())
            assertTrue(source.exists() && other.exists())
        } finally { cache.deleteRecursively() }
    }

    @Test fun preparedCopyOfALongNonLatinNameFitsTheFileNameLimit() {
        val cache = Files.createTempDirectory("pdf-share-test").toFile()
        try {
            val source = File(cache, "d".repeat(64) + ".pdf").apply { writeText("PDF-D") }
            val copy = PdfShareFiles.prepare(cache, source, "講".repeat(120))
            assertWellFormedAndShort(copy.name)
            assertEquals("PDF-D", copy.readText())
        } finally { cache.deleteRecursively() }
    }

    @Test fun preparedCopyIsCoveredByTheFileProviderPaths() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val source = File(context.cacheDir, "c".repeat(64) + ".pdf").apply { writeText("PDF") }
        try {
            val copy = PdfShareFiles.prepare(context.cacheDir, source, "Lecture 3")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", copy)
            assertEquals("/cache/${PdfShareFiles.SHARE_DIRECTORY}/${copy.parentFile!!.name}/Lecture 3.pdf", uri.path)
        } finally {
            source.delete()
            File(context.cacheDir, PdfShareFiles.SHARE_DIRECTORY).deleteRecursively()
        }
    }

    private fun String.utf8Size(): Int = toByteArray(Charsets.UTF_8).size

    /** Asserts that [name] has no unpaired surrogate, ends with `.pdf` and fits the 255 byte limit of a file name. */
    private fun assertWellFormedAndShort(name: String) {
        assertEquals(name, String(name.toByteArray(Charsets.UTF_8), Charsets.UTF_8))
        assertTrue(name, name.endsWith(".pdf"))
        assertTrue(name, name.utf8Size() <= 255)
    }
}
