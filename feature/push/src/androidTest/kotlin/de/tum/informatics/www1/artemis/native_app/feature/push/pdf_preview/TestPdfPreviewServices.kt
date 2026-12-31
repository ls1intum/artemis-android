package de.tum.informatics.www1.artemis.native_app.feature.push.pdf_preview

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.PdfPreviewService
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Never finishes, like a renderer stuck in native code, until its watchdog ends the process.
 */
class StallingPdfPreviewService : PdfPreviewService() {
    override val deadlineMillis: Long = 1_500L

    override fun render(pdf: ParcelFileDescriptor, output: ParcelFileDescriptor): Boolean {
        while (true) {
            try {
                Thread.sleep(Long.MAX_VALUE)
            } catch (_: InterruptedException) {
                // Keeps stalling.
            }
        }
    }
}

/**
 * Crashes its process while rendering.
 */
class CrashingPdfPreviewService : PdfPreviewService() {
    override fun render(pdf: ParcelFileDescriptor, output: ParcelFileDescriptor): Boolean {
        throw UnsupportedOperationException("crash of the worker")
    }
}

/**
 * Renders, but replies only after the app gave up.
 */
class SlowPdfPreviewService : PdfPreviewService() {
    override fun render(pdf: ParcelFileDescriptor, output: ParcelFileDescriptor): Boolean {
        Thread.sleep(SLOW_RENDER_MILLIS)
        return super.render(pdf, output)
    }

    companion object {
        const val SLOW_RENDER_MILLIS = 3_200L
    }
}

/**
 * Renders like the real worker. Bound with [ACTION_QUERY], which a test does next to the binding of the app to keep the
 * worker alive, it answers [MSG_QUERY] with the number of descriptors the worker received in arg1 and the number of
 * those still open in arg2.
 */
class DescriptorReportingPdfPreviewService : PdfPreviewService() {
    private val received = CopyOnWriteArrayList<String>()

    override fun render(pdf: ParcelFileDescriptor, output: ParcelFileDescriptor): Boolean {
        received += target(pdf.fd)
        received += target(output.fd)
        return super.render(pdf, output)
    }

    override fun onBind(intent: Intent?): IBinder {
        if (intent?.action != ACTION_QUERY) return super.onBind(intent)
        return Messenger(Handler(Looper.getMainLooper()) { message ->
            if (message.what == MSG_QUERY) {
                val open = File("/proc/self/fd").listFiles().orEmpty().map { fd -> target(fd.name.toInt()) }.filter { it in received }
                val reply = Message.obtain(null, MSG_QUERY, received.size, open.size)
                reply.data = Bundle().apply { putString(KEY_OPEN, open.joinToString()) }
                message.replyTo.send(reply)
            }
            true
        }).binder
    }

    private fun target(fd: Int): String = try {
        Os.readlink("/proc/self/fd/$fd")
    } catch (_: ErrnoException) {
        ""
    }

    companion object {
        const val ACTION_QUERY = "query"

        const val MSG_QUERY = 99

        const val KEY_OPEN = "open"
    }
}

/**
 * Writes where it runs instead of a preview.
 */
class ProcessReportingPdfPreviewService : PdfPreviewService() {
    override fun render(pdf: ParcelFileDescriptor, output: ParcelFileDescriptor): Boolean {
        val report = "${Process.myPid()} ${Process.myUid()} ${Process.isIsolated()}"
        FileOutputStream(output.fileDescriptor).write(report.toByteArray())
        return true
    }
}
