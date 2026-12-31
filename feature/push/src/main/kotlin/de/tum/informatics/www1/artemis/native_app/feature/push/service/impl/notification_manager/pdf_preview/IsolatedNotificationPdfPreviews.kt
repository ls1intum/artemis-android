package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.ui.media.NotificationImageLoader
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationPdfPreviews
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit

/**
 * Renders the previews of pdfs in workers in isolated processes, see [PdfPreviewService]. The app downloads the pdf and
 * hands the worker only a descriptor to read it and one to write the preview to. Renders run one at a time. A worker
 * that does not reply in time, crashes or cannot be bound gives no preview, the notification then shows the text.
 * A worker that may still run, because it timed out, its render was cancelled or its binding died after it got the
 * pdf, must have died before the next one is started; if its death is not confirmed in time, previews stay disabled
 * while the process of the app lives.
 * @param pdfRoot the folder of the downloaded pdfs.
 * @param download loads the bytes of the pdf of a path for a session, null if it is no pdf of the server, the session has
 * ended or the pdf could not be loaded.
 * @param writePdf writes the downloaded pdf to its file.
 */
internal class IsolatedNotificationPdfPreviews(
    private val pdfRoot: File,
    private val download: suspend (token: SessionToken, path: String) -> ByteArray?,
    private val workers: PdfPreviewWorkers,
    private val deadlineMillis: Long = PdfPreviewProtocol.DEADLINE_MILLIS,
    private val lockWaitMillis: Long = LOCK_WAIT_MILLIS,
    private val writePdf: (File, ByteArray) -> Unit = { file, bytes -> file.writeBytes(bytes) }
) : NotificationPdfPreviews {

    /**
     * A render, from the moment it is requested to the reply of the worker. Its result is completed early once it is
     * ended, e.g. because its session ended.
     */
    private class Operation(val id: Long, val token: SessionToken) {
        val result = CompletableDeferred<Boolean>()

        val isEnded: Boolean
            get() = result.isCompleted

        @Volatile
        var isReplied = false
    }

    /**
     * Held for the whole render, so that only one worker runs at a time.
     */
    private val renderMutex = Mutex()

    /**
     * Guards [nextOperationId], [operations] and [activeFiles], which the replies and [deleteAll] use as well.
     */
    private val lock = Any()

    private var nextOperationId = 0L

    private val operations = mutableMapOf<Long, Operation>()

    private val activeFiles = mutableSetOf<File>()

    /**
     * The death of a worker that may still run, guarded by [renderMutex].
     */
    private var pendingDeath: CompletableDeferred<Unit>? = null

    @Volatile
    private var isDisabled = false

    /**
     * Receives the replies and the callbacks of the connections, so that they never wait for the main thread.
     */
    private val callbackHandler: Handler by lazy {
        Handler(HandlerThread("notification-pdf-previews").apply { start() }.looper)
    }

    private val callbackExecutor = Executor { command -> callbackHandler.post(command) }

    private val replies: Messenger by lazy { Messenger(Handler(callbackHandler.looper) { message -> onReply(message) }) }

    override suspend fun render(token: SessionToken, path: String, output: File): Boolean = withContext(Dispatchers.IO) {
        if (isDisabled) return@withContext false
        // Registered before it waits for its turn, so that the end of the session also ends a render that waits.
        val operation = synchronized(lock) {
            Operation(++nextOperationId, token).also { operations[it.id] = it }
        }
        try {
            // A build does not wait longer than the renders before it can take.
            renderMutex.withLockWithin(lockWaitMillis) { renderLocked(operation, path, output) } ?: false
        } finally {
            synchronized(lock) { operations.remove(operation.id) }
        }
    }

    override fun deleteAll() {
        synchronized(lock) {
            operations.values.forEach { operation -> operation.result.complete(false) }
        }
        pdfRoot.deleteRecursively()
    }

    private suspend fun renderLocked(operation: Operation, path: String, output: File): Boolean {
        // Previews may have been disabled or the session ended while this render waited for its turn.
        if (isDisabled || operation.isEnded) return false
        val previousDeath = pendingDeath
        if (previousDeath != null) {
            if (withTimeoutOrNull(deadlineMillis) { previousDeath.await() } == null) {
                isDisabled = true
                return false
            }
            pendingDeath = null
        }
        sweep()
        if (operation.isEnded) return false
        val bytes = download(operation.token, path) ?: return false
        val pdfFile = savePdf(operation, bytes) ?: return false
        try {
            return runWorker(operation, pdfFile, output)
        } finally {
            synchronized(lock) { activeFiles.remove(pdfFile) }
            pdfFile.delete()
        }
    }

    /**
     * @return the downloaded pdf, null if it could not be written or the session ended meanwhile.
     */
    private fun savePdf(operation: Operation, bytes: ByteArray): File? {
        // Checked while holding the lock that the end of the session takes, so that no pdf is written once all of them
        // were deleted.
        val file = synchronized(lock) {
            if (operation.isEnded) return null
            if (!pdfRoot.isDirectory && !pdfRoot.mkdirs()) return null
            File(pdfRoot, "${UUID.randomUUID()}.pdf").also(activeFiles::add)
        }
        return try {
            writePdf(file, bytes)
            file
        } catch (_: IOException) {
            synchronized(lock) { activeFiles.remove(file) }
            file.delete()
            null
        }
    }

    private suspend fun runWorker(operation: Operation, pdfFile: File, output: File): Boolean {
        val pdf = try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        } catch (_: IOException) {
            return false
        }
        val out = try {
            ParcelFileDescriptor.open(
                output,
                ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
            )
        } catch (_: IOException) {
            pdf.close()
            return false
        }
        val connection = WorkerConnection(operation, pdf, out)
        try {
            if (operation.isEnded) return false
            // A process of its own for every render. The system accepts only letters, digits, underscores and dots.
            val instanceName = "pdf_preview_${operation.id}_${UUID.randomUUID().toString().replace("-", "")}"
            if (!workers.bind(instanceName, callbackExecutor, connection)) return false
            return withTimeoutOrNull(deadlineMillis) { operation.result.await() } ?: false
        } finally {
            // Nothing is sent once closed, so the worker never gets the pdf after this.
            val wasSent = connection.close()
            if (wasSent && !operation.isReplied && !connection.death.isCompleted) pendingDeath = connection.death
            workers.unbind(connection)
            pdf.close()
            out.close()
        }
    }

    private fun onReply(message: Message): Boolean {
        if (message.what != PdfPreviewProtocol.MSG_RESULT) return false
        val id = message.data.getLong(PdfPreviewProtocol.KEY_OPERATION, NO_OPERATION)
        // A late reply of an operation that ended, e.g. after a timeout, is ignored.
        val operation = synchronized(lock) { operations[id] } ?: return true
        operation.isReplied = true
        operation.result.complete(message.arg1 == PdfPreviewProtocol.RESULT_OK)
        return true
    }

    /**
     * Deletes the pdfs that are older than an hour and not in use, e.g. left over when the process ended.
     */
    private fun sweep() {
        val now = System.currentTimeMillis()
        val active = synchronized(lock) { activeFiles.toSet() }
        pdfRoot.listFiles()?.forEach { file ->
            if (file !in active && now - file.lastModified() > STALE_MILLIS) file.delete()
        }
    }

    /**
     * Sends the request once the worker is connected and notices its death by its binder, also after the worker was
     * unbound. The callbacks of the connection end the render, but never confirm the death.
     */
    private inner class WorkerConnection(
        private val operation: Operation,
        private val pdf: ParcelFileDescriptor,
        private val output: ParcelFileDescriptor
    ) : ServiceConnection {

        val death = CompletableDeferred<Unit>()

        private var isClosed = false

        private var isSent = false

        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder == null) {
                operation.result.complete(false)
                return
            }
            try {
                binder.linkToDeath({ onDeath() }, 0)
            } catch (_: RemoteException) {
                onDeath()
                return
            }
            synchronized(this) {
                if (isClosed) return
                val message = Message.obtain(null, PdfPreviewProtocol.MSG_RENDER)
                message.data = Bundle().apply {
                    putLong(PdfPreviewProtocol.KEY_OPERATION, operation.id)
                    putParcelable(PdfPreviewProtocol.KEY_PDF, pdf)
                    putParcelable(PdfPreviewProtocol.KEY_OUTPUT, output)
                }
                message.replyTo = replies
                try {
                    Messenger(binder).send(message)
                    isSent = true
                } catch (_: RemoteException) {
                    operation.result.complete(false)
                }
            }
        }

        /**
         * The connection was lost, which the framework also reports when it tears a binding down while the process of
         * the worker lives: the render fails, and only the death of the binder lets the next worker start.
         */
        override fun onServiceDisconnected(name: ComponentName?) {
            operation.result.complete(false)
        }

        /**
         * The binding cannot be used anymore, which does not mean that the process of the worker ended: the render
         * fails, and the next worker still waits for the death of this one.
         */
        override fun onBindingDied(name: ComponentName?) {
            operation.result.complete(false)
        }

        override fun onNullBinding(name: ComponentName?) {
            operation.result.complete(false)
        }

        private fun onDeath() {
            death.complete(Unit)
            operation.result.complete(false)
        }

        /**
         * @return true if the request was sent.
         */
        fun close(): Boolean = synchronized(this) {
            isClosed = true
            isSent
        }
    }

    companion object {
        const val FOLDER = "notification_pdf"

        private const val NO_OPERATION = -1L

        private val STALE_MILLIS = TimeUnit.HOURS.toMillis(1)

        private val LOCK_WAIT_MILLIS = TimeUnit.SECONDS.toMillis(30)

        /**
         * Downloads the pdfs with the login of the session, see [NotificationImageLoader.loadPdfBytes].
         */
        fun of(context: Context, sessionGate: SessionGate) = IsolatedNotificationPdfPreviews(
            pdfRoot = File(context.cacheDir, FOLDER),
            download = { token, path ->
                // The render of a session that has ended must not use the login of another one.
                val session = sessionGate.currentSnapshot()?.takeIf { current -> current.token == token }
                val pdfUrl = NotificationImageLoader.resolve(path, token.serverUrl)
                if (session == null || pdfUrl == null) {
                    null
                } else {
                    NotificationImageLoader.loadPdfBytes(pdfUrl, token.serverUrl, session.authToken)
                }
            },
            workers = PdfPreviewWorkers.isolated(context.applicationContext)
        )
    }
}
