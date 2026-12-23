package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload

import android.graphics.BitmapFactory

/**
 * Checks an image that another app shares. Neither the type nor the name that the other app states are trusted.
 */
internal object SharedImageReader {

    private const val MAX_NAME_LENGTH = 64

    private const val IMAGE_FALLBACK_NAME = "image"

    private const val FILE_FALLBACK_NAME = "file"

    private val EXTENSION_BY_MIME_TYPE = mapOf(
        "image/png" to "png",
        "image/jpeg" to "jpg",
        "image/gif" to "gif"
    )

    private val UNSAFE_NAME_CHARS = Regex("[^A-Za-z0-9_-]+")

    /**
     * @return the extension of a PNG, JPEG or GIF, null for any other content.
     */
    fun imageExtension(bytes: ByteArray): String? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        return EXTENSION_BY_MIME_TYPE[options.outMimeType]
    }

    /**
     * The name becomes part of a request header and of markdown, only chars without a meaning in either are kept. A
     * name without any such char is replaced by one that fits the type, "image" or "file".
     */
    internal fun safeFileName(name: String, extension: String): String {
        val safeName = name.substringBeforeLast('.')
            .replace(UNSAFE_NAME_CHARS, "-")
            .take(MAX_NAME_LENGTH)
            .trim('-')
            .ifEmpty { if (extension in EXTENSION_BY_MIME_TYPE.values) IMAGE_FALLBACK_NAME else FILE_FALLBACK_NAME }
        return "$safeName.$extension"
    }
}
