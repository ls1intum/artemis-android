package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview

import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.os.RemoteException
import androidx.core.graphics.createBitmap
import androidx.core.os.BundleCompat
import java.io.FileOutputStream
import java.io.IOException

/**
 * Renders the first page of a pdf as the preview of a notification. A pdf is uploaded by another user and would be
 * parsed without any action of the user, so the service runs in an isolated process of its own: it has no permissions,
 * no network, no files and no data of the app, only the two descriptors of a request. It is bound for a single render
 * and ends itself once the render takes longer than [deadlineMillis], also while the renderer is stuck in native code.
 */
open class PdfPreviewService : Service() {

    /**
     * The time after which the process ends itself.
     */
    protected open val deadlineMillis: Long = PdfPreviewProtocol.DEADLINE_MILLIS

    private lateinit var worker: HandlerThread

    private lateinit var workerHandler: Handler

    /**
     * Receives the requests on the main thread, which only hands them to the worker thread and so stays responsive.
     */
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { message -> receive(message) })

    override fun onCreate() {
        super.onCreate()
        worker = HandlerThread("pdf-preview").apply { start() }
        workerHandler = Handler(worker.looper)
    }

    override fun onDestroy() {
        worker.quitSafely()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder = messenger.binder

    private fun receive(message: Message): Boolean {
        if (message.what != PdfPreviewProtocol.MSG_RENDER) return false
        val replyTo = message.replyTo
        var operation = 0L
        var pdf: ParcelFileDescriptor? = null
        var output: ParcelFileDescriptor? = null
        try {
            val data = message.data
            operation = data.getLong(PdfPreviewProtocol.KEY_OPERATION)
            pdf = BundleCompat.getParcelable(data, PdfPreviewProtocol.KEY_PDF, ParcelFileDescriptor::class.java)
            output = BundleCompat.getParcelable(data, PdfPreviewProtocol.KEY_OUTPUT, ParcelFileDescriptor::class.java)
        } catch (_: RuntimeException) {
            // A request that cannot be read fails like one without descriptors.
        }
        workerHandler.post {
            val isRendered = try {
                pdf != null && output != null && renderWithDeadline(pdf, output)
            } finally {
                pdf.closeQuietly()
                output.closeQuietly()
            }
            reply(replyTo, operation, isRendered)
        }
        return true
    }

    private fun renderWithDeadline(pdf: ParcelFileDescriptor, output: ParcelFileDescriptor): Boolean {
        // Armed before the native renderer runs, which cannot be interrupted.
        val watchdog = Thread(
            {
                try {
                    Thread.sleep(deadlineMillis)
                    Process.killProcess(Process.myPid())
                } catch (_: InterruptedException) {
                    // The render ended in time.
                }
            },
            "pdf-preview-watchdog"
        )
        watchdog.isDaemon = true
        watchdog.start()
        return try {
            render(pdf, output)
        } catch (_: IOException) {
            // A malformed pdf.
            false
        } catch (_: SecurityException) {
            // A pdf with a password.
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IllegalStateException) {
            false
        } finally {
            watchdog.interrupt()
        }
    }

    /**
     * Renders the first page on a white background, scaled to [PdfPreviewGeometry.LONGEST_SIDE_PX], into [output] as a
     * jpeg. Runs on the worker thread, the caller closes both descriptors.
     * @return true if the preview was written completely.
     */
    protected open fun render(pdf: ParcelFileDescriptor, output: ParcelFileDescriptor): Boolean {
        PdfRenderer(pdf).use { renderer ->
            if (renderer.pageCount <= 0) return false
            renderer.openPage(0).use { page ->
                val size = PdfPreviewGeometry.previewSize(page.width, page.height) ?: return false
                val bitmap = createBitmap(size.width, size.height)
                try {
                    // A page without a background would be transparent, which a jpeg shows black.
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    // The stream does not own the descriptor, it is closed by the caller.
                    val stream = FileOutputStream(output.fileDescriptor)
                    val isCompressed = bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
                    stream.flush()
                    return isCompressed
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun reply(replyTo: Messenger?, operation: Long, isRendered: Boolean) {
        if (replyTo == null) return
        val message = Message.obtain(null, PdfPreviewProtocol.MSG_RESULT)
        message.arg1 = if (isRendered) PdfPreviewProtocol.RESULT_OK else PdfPreviewProtocol.RESULT_FAILED
        message.data = Bundle().apply { putLong(PdfPreviewProtocol.KEY_OPERATION, operation) }
        try {
            replyTo.send(message)
        } catch (_: RemoteException) {
            // The app gave up on the render.
        }
    }

    private fun ParcelFileDescriptor?.closeQuietly() {
        try {
            this?.close()
        } catch (_: IOException) {
            // Closed anyway.
        }
    }

    private companion object {
        const val JPEG_QUALITY = 85
    }
}
