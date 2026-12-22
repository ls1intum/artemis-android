package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview

/**
 * The size of the preview of a pdf page.
 */
internal object PdfPreviewGeometry {

    const val LONGEST_SIDE_PX = 1024

    data class PreviewSize(val width: Int, val height: Int)

    /**
     * Scales the page, keeping its aspect, so that its longest side is [LONGEST_SIDE_PX]. The other side is rounded to
     * the nearest pixel and at least one pixel. The size of a page comes from the file, the arithmetic cannot overflow
     * for any size.
     * @return null if the page has no positive size.
     */
    fun previewSize(pageWidth: Int, pageHeight: Int): PreviewSize? {
        if (pageWidth <= 0 || pageHeight <= 0) return null
        val longestSide = maxOf(pageWidth, pageHeight).toLong()
        val target = LONGEST_SIDE_PX.toLong()
        fun scaled(side: Int): Int = ((side * target * 2 + longestSide) / (longestSide * 2)).coerceIn(1L, target).toInt()
        return PreviewSize(scaled(pageWidth), scaled(pageHeight))
    }
}
