package de.tum.informatics.www1.artemis.native_app.feature.push.pdf_preview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.PdfPreviewGeometry
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.PdfPreviewGeometry.PreviewSize
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
class PdfPreviewGeometryTest {

    @Test
    fun `the longest side is scaled to the preview size, keeping the aspect`() {
        // An A4 page in points is scaled up, a large page down.
        assertEquals(PreviewSize(724, 1024), PdfPreviewGeometry.previewSize(595, 842))
        assertEquals(PreviewSize(1024, 724), PdfPreviewGeometry.previewSize(842, 595))
        assertEquals(PreviewSize(1024, 512), PdfPreviewGeometry.previewSize(4000, 2000))
        assertEquals(PreviewSize(1024, 1024), PdfPreviewGeometry.previewSize(1, 1))
    }

    @Test
    fun `the other side is rounded to the nearest pixel`() {
        // 1024 * 2 / 3 = 682.67 and 1024 / 3 = 341.33.
        assertEquals(PreviewSize(1024, 683), PdfPreviewGeometry.previewSize(3, 2))
        assertEquals(PreviewSize(341, 1024), PdfPreviewGeometry.previewSize(1, 3))
    }

    @Test
    fun `an extreme aspect keeps at least one pixel without overflowing`() {
        assertEquals(PreviewSize(1024, 1), PdfPreviewGeometry.previewSize(100_000, 1))
        assertEquals(PreviewSize(1, 1024), PdfPreviewGeometry.previewSize(1, Int.MAX_VALUE))
        assertEquals(PreviewSize(1024, 1024), PdfPreviewGeometry.previewSize(Int.MAX_VALUE, Int.MAX_VALUE))
        assertEquals(PreviewSize(1024, 512), PdfPreviewGeometry.previewSize(Int.MAX_VALUE, Int.MAX_VALUE / 2))
    }

    @Test
    fun `a page without a positive size has no preview`() {
        listOf(0 to 10, 10 to 0, -1 to 10, 10 to -5, 0 to 0, Int.MIN_VALUE to Int.MIN_VALUE).forEach { (width, height) ->
            assertNull(PdfPreviewGeometry.previewSize(width, height), "$width x $height")
        }
    }
}
