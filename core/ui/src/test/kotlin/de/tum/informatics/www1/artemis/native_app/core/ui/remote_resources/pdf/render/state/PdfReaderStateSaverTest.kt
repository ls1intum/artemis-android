package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.state

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PdfReaderStateSaverTest {

    private val pdfFile = PdfFile(
        "https://artemis.example.org/api/core/files/a.pdf",
        "token",
        "a.pdf",
        "https://artemis.example.org"
    )

    private val scope = SaverScope { true }

    @Test
    fun `test GIVEN a horizontal state WHEN saving and restoring it THEN the server url is kept`() {
        val restored = roundTrip(HorizontalPdfReaderState.Saver, HorizontalPdfReaderState(pdfFile, isZoomEnabled = true))

        assertEquals(pdfFile.serverUrl, restored?.pdfFile?.serverUrl)
        assertEquals(true, restored?.isZoomEnabled)
    }

    @Test
    fun `test GIVEN a horizontal state in the previous format WHEN restoring it THEN nothing is restored`() {
        assertNull(restore(HorizontalPdfReaderState.Saver, listOf(pdfFile.url, "token", "a.pdf", true)))
    }

    @Test
    fun `test GIVEN a vertical state WHEN saving and restoring it THEN the server url is kept`() {
        val restored = roundTrip(VerticalPdfReaderState.Saver, VerticalPdfReaderState(pdfFile, isZoomEnabled = true))

        assertEquals(pdfFile.serverUrl, restored?.pdfFile?.serverUrl)
        assertEquals(true, restored?.isZoomEnabled)
    }

    @Test
    fun `test GIVEN a vertical state in the previous format WHEN restoring it THEN nothing is restored`() {
        assertNull(restore(VerticalPdfReaderState.Saver, listOf(pdfFile.url, "token", "a.pdf", true, 0, 0)))
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> roundTrip(saver: Saver<T, *>, value: T): T? {
        val typedSaver = saver as Saver<T, Any>
        val saved = with(typedSaver) { scope.save(value) } ?: return null
        return typedSaver.restore(saved)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> restore(saver: Saver<T, *>, saved: List<Any>): T? =
        (saver as Saver<T, Any>).restore(saved)
}
