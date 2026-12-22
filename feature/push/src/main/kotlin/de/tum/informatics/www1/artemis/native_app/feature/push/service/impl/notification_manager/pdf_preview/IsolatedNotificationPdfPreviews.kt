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
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.media.NotificationImageLoader
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
 * @param pdfRoot the folder of the downloaded pdfs, a folder per account.
 * @param download loads the bytes of the pdf of a path for an account, null if it is no pdf of the server, the account
 * is not signed in anymore or the pdf could not be loaded.
 * @param writePdf writes the downloaded pdf to its file.
 */
internal class IsolatedNotificationPdfPreviews(
    private val pdfRoot: File,
    private val download: suspend (accountScope: String, path: String) -> ByteArray?,
    private val workers: PdfPreviewWorkers,
    private val deadlineMillis: Long = PdfPreviewProtocol.DEADLINE_MILLIS,
    private val lockWaitMillis: Long = LOCK_WAIT_MILLIS,
    private val writePdf: (File, ByteArray) -> Unit = { file, bytes -> file.writeBytes(bytes) }
) : NotificationPdfPreviews {

    /**
     * A render, from the moment it is requested to the reply of the worker. Its result is completed early once it is
     * ended, e.g. because its account was deleted.
     */
    private class Operation(val id: Long, val accountScope: String) {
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
     * Guards [nextOperationId], [operations] and [activeFiles], which the replies and [deleteAccount] use as well.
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

    override suspend fun render(accountScope: String, path: String, output: File): Boolean = withContext(Dispatchers.IO) {
        if (isDisabled) return@withContext false
        // Registered before it waits for its turn, so that deleting the account also ends a render that waits.
        val operation = synchronized(lock) {
            Operation(++nextOperationId, accountScope).also { operations[it.id] = it }
        }
        try {
            // A build does not wait longer than the renders before it can take.
            renderMutex.withLockWithin(lockWaitMillis) { renderLocked(operation, path, output) } ?: false
        } finally {
            synchronized(lock) { operations.remove(operation.id) }
        }
    }

    override fun deleteAccount(accountScope: String) {
        val folder = folderOf(accountScope)
        synchronized(lock) {
            operations.values
                .filter { operation -> operation.accountScope == accountScope }
                .forEach { operation -> operation.result.complete(false) }
        }
        folder.deleteRecursively()
    }

    private suspend fun renderLocked(operation: Operation, path: String, output: File): Boolean {
        // Previews may have been disabled or the account deleted while this render waited for its turn.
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
        val bytes = download(operation.accountScope, path) ?: return false
        val pdfFile = savePdf(operation, bytes) ?: return false
        try {
            return runWorker(operation, pdfFile, output)
        } finally {
            synchronized(lock) { activeFiles.remove(pdfFile) }
            pdfFile.delete()
        }
    }

    /**
     * @return the downloaded pdf in the folder of the account, null if it could not be written or the account was
     * deleted meanwhile.
     */
    private fun savePdf(operation: Operation, bytes: ByteArray): File? {
        // Checked while holding the lock that the deletion of the account takes, so that its folder is not created
        // again once it was deleted.
        val file = synchronized(lock) {
            if (operation.isEnded) return null
            val folder = folderOf(operation.accountScope)
            if (!folder.isDirectory && !folder.mkdirs()) return null
            File(folder, "${UUID.randomUUID()}.pdf").also(activeFiles::add)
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
        pdfRoot.listFiles()?.forEach { folder ->
            folder.listFiles()?.forEach { file ->
                if (file !in active && now - file.lastModified() > STALE_MILLIS) file.delete()
            }
        }
    }

    private fun folderOf(accountScope: String): File = File(pdfRoot, NotificationImageFiles.folderName(accountScope))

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
         * Downloads the pdfs from the server that is signed in, see [NotificationImageLoader.loadPdfBytes].
         */
        fun of(
            context: Context,
            serverConfigurationService: ServerConfigurationService,
            accountService: AccountService
        ) = IsolatedNotificationPdfPreviews(
            pdfRoot = File(context.cacheDir, FOLDER),
            download = { accountScope, path ->
                val serverUrl = serverConfigurationService.serverUrl.first()
                val authentication = accountService.authenticationData.first() as? AccountService.AuthenticationData.LoggedIn
                val pdfUrl = NotificationImageLoader.resolve(path, serverUrl)
                // The render of an account that is not signed in anymore must not use the login of another one.
                val isSameAccount = authentication != null && notificationAccountScope(authentication.username, serverUrl) == accountScope
                if (authentication == null || pdfUrl == null || !isSameAccount) {
                    null
                } else {
                    NotificationImageLoader.loadPdfBytes(pdfUrl, serverUrl, authentication.authToken)
                }
            },
            workers = PdfPreviewWorkers.isolated(context.applicationContext)
        )
    }
}
