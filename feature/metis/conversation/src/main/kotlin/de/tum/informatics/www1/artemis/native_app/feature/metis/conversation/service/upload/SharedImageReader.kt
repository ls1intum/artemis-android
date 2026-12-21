package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload

import android.content.ContentResolver
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.IOException

internal class UnsupportedSharedImageException : IOException()

/**
 * Reads an image that another app shares. Neither the type nor the name that the other app states are trusted.
 * Blocking provider work; call on Dispatchers.IO.
 */
internal object SharedImageReader {

    private const val MAX_NAME_LENGTH = 64

    private const val FALLBACK_NAME = "image"

    private val EXTENSION_BY_MIME_TYPE = mapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/gif" to "gif"
    )

    private val UNSAFE_NAME_CHARS = Regex("[^A-Za-z0-9_-]+")

    /**
     * @throws UnsupportedSharedImageException if the content is no PNG, JPEG or GIF.
     * @throws UploadContentTooLargeException if the content is larger than the limit for uploads.
     */
    fun read(resolver: ContentResolver, uri: Uri): UploadContent {
        val content = UploadContentReader.read(resolver, uri)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(content.bytes, 0, content.bytes.size, options)
        val extension = EXTENSION_BY_MIME_TYPE[options.outMimeType] ?: throw UnsupportedSharedImageException()
        return UploadContent(safeFileName(content.fileName, extension), content.bytes)
    }

    /**
     * The name becomes part of a request header and of markdown, only chars without a meaning in either are kept.
     */
    internal fun safeFileName(name: String, extension: String): String {
        val safeName = name.substringBeforeLast('.')
            .replace(UNSAFE_NAME_CHARS, "-")
            .take(MAX_NAME_LENGTH)
            .trim('-')
            .ifEmpty { FALLBACK_NAME }
        return "$safeName.$extension"
    }
}
