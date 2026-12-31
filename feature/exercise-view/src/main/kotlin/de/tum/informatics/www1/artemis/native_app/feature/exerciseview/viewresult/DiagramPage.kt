package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult

import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.Closeable
import java.io.FileOutputStream

/** Draws sections of a PDF page. The document stays in memory and never reaches the file system. */
internal class DiagramPage(pdf: ByteArray) : Closeable {
    private val renderer: PdfRenderer
    private val page: PdfRenderer.Page
    private var closed = false

    init {
        val memory = Os.memfd_create("diagram", 0)
        val file = try {
            FileOutputStream(memory).write(pdf)
            ParcelFileDescriptor.dup(memory)
        } finally {
            Os.close(memory)
        }
        renderer = PdfRenderer(file)
        page = renderer.openPage(0)
    }

    /** Draws the part of the page that is visible in a viewport. Returns null after [close]. */
    @Synchronized
    fun draw(width: Int, height: Int, scale: Float, x: Float, y: Float): Bitmap? {
        if (closed) return null
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val transform = Matrix().apply { setScale(scale, scale); postTranslate(x, y) }
        page.render(bitmap, null, transform, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        return bitmap
    }

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        page.close()
        renderer.close()
    }
}
