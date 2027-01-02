package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.ContextCompat.getString
import androidx.core.content.FileProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.media.mediaHttpClient
import de.tum.informatics.www1.artemis.native_app.core.ui.media.withMediaResponse
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.BaseFile
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.createFileShareChooser
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.PdfRendering
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.state.PdfReaderState
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

private const val TAG = "PdfFile"

/**
 * Class representing a PDF file that can be downloaded and shared. Used for lecture unit
 * attachments and pdf attachments sent to the chat.
 *
 * @property url The URL of the PDF file.
 * @property authToken The authentication token used for downloading the file.
 * @property filename The name of the file.
 * @property serverUrl The URL of the configured server; only requests to it carry the cookie.
 */
class PdfFile(
    override val url: String,
    override val authToken: String,
    override val filename: String,
    override val serverUrl: String,
    documentScopeKey: String,
    /** An already authenticated file owned by the caller (e.g. an embedded review); it is rendered as is. */
    private val localFile: File? = null,
    /** Gets one PUT request after the file was loaded. */
    completionUrl: String? = null,
) : BaseFile(authToken, filename, url, serverUrl) {

    // Position identity deliberately ignores token/version queries. Bytes belong only to this open
    // reader: reuse between modes, but fetch again after dismissal/reopen even at a stable URL.
    private val readerCacheKey = "$documentScopeKey:${java.util.UUID.randomUUID()}"

    private val pendingCompletionUrl = AtomicReference(completionUrl)

    private var pageOwners = 0
    private var retainedDocument: PdfDocumentCache.Lease? = null

    @Synchronized
    fun retainOpenDocument(): AutoCloseable {
        pageOwners++
        val closed = java.util.concurrent.atomic.AtomicBoolean(false)
        return AutoCloseable {
            if (closed.compareAndSet(false, true)) {
                synchronized(this) {
                    pageOwners--
                    if (pageOwners == 0) {
                        retainedDocument?.close()
                        retainedDocument = null
                    }
                }
            }
        }
    }

    val hasRetainedDocument: Boolean
        @Synchronized get() = retainedDocument?.file?.exists() == true

    @Synchronized
    private fun retainValidatedBytes(cache: PdfDocumentCache, file: File) {
        if (pageOwners > 0 && retainedDocument == null) retainedDocument = cache.retain(file)
    }

    fun load(
        coroutineScope: CoroutineScope,
        context: Context,
        state: PdfReaderState,
        width: Int,
        height: Int,
        portrait: Boolean,
    ): kotlinx.coroutines.Job {
        val generation = state.beginLoad()
        localFile?.let { local ->
            return coroutineScope.launch(Dispatchers.IO) {
                var rendering: PdfRendering? = null
                try {
                    val descriptor = ParcelFileDescriptor.open(local, ParcelFileDescriptor.MODE_READ_ONLY)
                    rendering =
                        try {
                            PdfRendering(descriptor, width, height, portrait)
                        } catch (error: Throwable) {
                            descriptor.close()
                            throw error
                        }
                    ensureActive()
                    if (state.installLocalDocument(generation, local, rendering)) rendering = null
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (isActive && state.isCurrentLoad(generation)) state.mError = error
                } finally {
                    rendering?.close()
                }
            }
        }
        return coroutineScope.launch(Dispatchers.IO) {
            val cache = PdfDocumentCache.shared(context.applicationContext.cacheDir)
            var ownedLease: PdfDocumentCache.Lease? = null
            var rendering: PdfRendering? = null
            try {
                val owner = coroutineContext
                val retained =
                    synchronized(this@PdfFile) {
                        retainedDocument?.let {
                            cache.retain(it.file)
                                ?: throw IOException(
                                    "The opened PDF snapshot is unavailable; reopen it from the source"
                                )
                        }
                    }
                val lease =
                    retained
                        ?: cache.acquire(readerCacheKey) { target ->
                            withMediaResponse(
                                mediaHttpClient(serverUrl, authToken),
                                Request.Builder().url(url).build(),
                            ) { response ->
                                if (!response.isSuccessful)
                                    throw IOException("PDF request failed (${response.code})")
                                val body = response.body ?: throw IOException("Empty PDF response")
                                body.byteStream().use { input ->
                                    target.outputStream().use { output ->
                                        val buffer = ByteArray(8192)
                                        var total = 0L
                                        while (true) {
                                            owner.ensureActive()
                                            val count = input.read(buffer)
                                            if (count == -1) break
                                            output.write(buffer, 0, count)
                                            total += count
                                            if (
                                                body.contentLength() > 0 &&
                                                    state.isCurrentLoad(generation)
                                            ) {
                                                state.mLoadPercent =
                                                    (total * 100 / body.contentLength())
                                                        .toInt()
                                                        .coerceIn(0, 100)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                ownedLease = lease
                owner.ensureActive()
                val descriptor =
                    ParcelFileDescriptor.open(lease.file, ParcelFileDescriptor.MODE_READ_ONLY)
                rendering =
                    try {
                        PdfRendering(descriptor, width, height, portrait)
                    } catch (error: Throwable) {
                        descriptor.close()
                        throw error
                    }
                owner.ensureActive()
                retainValidatedBytes(cache, lease.file)
                if (state.installDocument(generation, lease, rendering)) {
                    ownedLease = null
                    rendering = null
                }
                reportCompletion()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                ownedLease?.let { cache.invalidate(it.file) }
                if (isActive && state.isCurrentLoad(generation)) state.mError = error
            } finally {
                rendering?.close()
                ownedLease?.close()
            }
        }
    }

    /**
     * Servers before 10.11 do not know this request, but have already completed the lecture units. A failure does not
     * concern the reader of the file, and closing the page must not stop the request.
     */
    private suspend fun reportCompletion() {
        val url = pendingCompletionUrl.getAndSet(null) ?: return
        withContext(NonCancellable) {
            try {
                withMediaResponse(
                    mediaHttpClient(serverUrl, authToken),
                    Request.Builder().url(url).put(ByteArray(0).toRequestBody()).build(),
                ) {}
            } catch (error: IOException) {
                Log.w(TAG, "Could not complete the lecture units", error)
            }
        }
    }

    /** Export the already authenticated file; DownloadManager must not forward a session cookie. */
    fun download(context: Context, file: File) {
        val lease = PdfDocumentCache.shared(context.cacheDir).retain(file) ?: return
        CoroutineScope(Dispatchers.IO).launch {
            val message =
                try {
                    de.tum.informatics.www1.artemis.native_app.core.ui.media.exportMediaFile(
                        context,
                        file,
                        filename,
                        "application/pdf",
                    )
                    R.string.file_downloading_toast
                } catch (_: Exception) {
                    R.string.file_error_downloading
                } finally {
                    lease.close()
                }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                android.widget.Toast.makeText(
                        context,
                        getString(context, message),
                        android.widget.Toast.LENGTH_SHORT,
                    )
                    .show()
            }
        }
    }

    override fun share(context: Context, file: File) {
        openShareChooser(context, prepareShare(context, file))
    }

    /** Copies [file] for sharing and returns its content URI. This reads and writes files, so call it off the main thread. */
    internal fun prepareShare(context: Context, file: File): Uri {
        // Share a copy named after the document; the cache file is named by a hash.
        val sharedFile = PdfShareFiles.prepare(context.cacheDir, file, filename)
        return try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                sharedFile,
            )
        } catch (error: Exception) {
            sharedFile.delete()
            throw error
        }
    }

    /** Opens the system chooser to share the copy at [pdfUri] that [prepareShare] returned. */
    internal fun openShareChooser(context: Context, pdfUri: Uri) {
        val shareIntent =
            Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                clipData =
                    ClipData(
                        "pdf",
                        arrayOf("application/pdf"),
                        ClipData.Item(pdfUri),
                    )
                putExtra(Intent.EXTRA_STREAM, pdfUri) // to support sharing to older applications
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        context.startActivity(
            createFileShareChooser(
                context,
                shareIntent,
                getString(context, R.string.pdf_view_share_title),
            )
        )
    }
}

@Composable
internal fun PdfImage(
    bitmap: () -> ImageBitmap,
    contentDescription: String = "",
) {
    Image(
        bitmap = bitmap(),
        contentDescription = contentDescription,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier.fillMaxWidth(),
    )
}
