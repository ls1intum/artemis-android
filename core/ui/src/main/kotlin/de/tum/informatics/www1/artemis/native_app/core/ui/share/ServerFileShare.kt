package de.tum.informatics.www1.artemis.native_app.core.ui.share

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.withResumed
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.media.mediaHttpClient
import de.tum.informatics.www1.artemis.native_app.core.ui.media.withMediaResponse
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.createFileShareChooser
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfShareFiles
import java.io.OutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Downloads a file of the server unchanged and opens the share sheet with it. Nothing is opened if the caller is
 * cancelled meanwhile.
 */
object ServerFileShare {

    private const val MAX_EXTENSION_LENGTH = 10
    private const val UNKNOWN_MIME_TYPE = "application/octet-stream"

    /**
     * Opens the share sheet with the downloaded file. If the user left the app during the download, it opens once they are
     * back, as an app in the background may not open it.
     * @throws IOException if the file cannot be downloaded or stored.
     */
    suspend fun share(
        context: Context,
        lifecycle: Lifecycle,
        file: ServerFile,
        name: String,
        serverUrl: String,
        authToken: String
    ) = share(context, lifecycle, file, name, serverUrl, authToken, openOutput = File::outputStream)

    /** [openOutput] opens the file for the download and exists for tests. */
    internal suspend fun share(
        context: Context,
        lifecycle: Lifecycle,
        file: ServerFile,
        name: String,
        serverUrl: String,
        authToken: String,
        openOutput: (File) -> OutputStream
    ) {
        val extension = extensionOf(file)
        val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: UNKNOWN_MIME_TYPE
        val uri = download(context, file, name, extension, serverUrl, authToken, openOutput)

        currentCoroutineContext().ensureActive()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            clipData = ClipData(name, arrayOf(mimeType), ClipData.Item(uri))
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = createFileShareChooser(context, sendIntent, context.getString(R.string.share_text_chooser_title))
        lifecycle.withResumed { context.startActivity(chooser) }
    }

    private suspend fun download(
        context: Context,
        file: ServerFile,
        name: String,
        extension: String,
        serverUrl: String,
        authToken: String,
        openOutput: (File) -> OutputStream
    ): Uri {
        val owner = currentCoroutineContext()
        val temporary = File(context.cacheDir, "share-${UUID.randomUUID()}.download")
        try {
            withMediaResponse(mediaHttpClient(serverUrl, authToken), Request.Builder().url(file.url).build()) { response ->
                try {
                    if (!response.isSuccessful) throw IOException("File request failed (${response.code})")
                    val body = response.body ?: throw IOException("Empty file response")
                    body.byteStream().use { input ->
                        openOutput(temporary).use { output ->
                            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                            while (true) {
                                owner.ensureActive()
                                val count = input.read(buffer)
                                if (count == -1) break
                                output.write(buffer, 0, count)
                            }
                        }
                    }
                } finally {
                    // This runs on a thread of the client. A cancelled caller does not wait for it and may have
                    // deleted the file before it was written.
                    if (!owner.isActive) temporary.delete()
                }
            }
            return withContext(Dispatchers.IO) {
                val sharedFile = PdfShareFiles.prepare(context.cacheDir, temporary, name, extension = extension)
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", sharedFile)
            }
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { temporary.delete() }
        }
    }

    private fun extensionOf(file: ServerFile): String =
        file.url.toHttpUrl().pathSegments.last()
            .substringAfterLast('.', missingDelimiterValue = "")
            .lowercase()
            .takeIf { extension -> extension.length <= MAX_EXTENSION_LENGTH && extension.all { it in 'a'..'z' || it in '0'..'9' } }
            .orEmpty()
}
