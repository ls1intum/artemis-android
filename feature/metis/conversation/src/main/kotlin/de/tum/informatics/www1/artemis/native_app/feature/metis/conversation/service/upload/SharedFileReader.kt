package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload

import android.content.ContentResolver
import android.net.Uri
import java.io.IOException

internal class UnsupportedSharedFileException : IOException()

/**
 * Reads a file that another app shares, an image or a PDF. Neither the type nor the name that the other app states are
 * trusted, the extension comes from the content. Blocking provider work; call on Dispatchers.IO.
 */
internal object SharedFileReader {

    private const val PDF_EXTENSION = "pdf"

    private val PDF_SIGNATURE = "%PDF-".toByteArray(Charsets.US_ASCII)

    /**
     * Reads the content once, so that the uploaded bytes are the checked bytes.
     * @throws UnsupportedSharedFileException if the content is no PNG, JPEG, GIF or PDF.
     * @throws UploadContentTooLargeException if the content is larger than the limit for uploads.
     */
    fun read(resolver: ContentResolver, uri: Uri): UploadContent {
        val content = UploadContentReader.read(resolver, uri)
        val extension = SharedImageReader.imageExtension(content.bytes)
            ?: PDF_EXTENSION.takeIf { isPdf(content.bytes) }
            ?: throw UnsupportedSharedFileException()
        return UploadContent(SharedImageReader.safeFileName(content.fileName, extension), content.bytes)
    }

    private fun isPdf(bytes: ByteArray): Boolean =
        bytes.size >= PDF_SIGNATURE.size && PDF_SIGNATURE.indices.all { bytes[it] == PDF_SIGNATURE[it] }
}
