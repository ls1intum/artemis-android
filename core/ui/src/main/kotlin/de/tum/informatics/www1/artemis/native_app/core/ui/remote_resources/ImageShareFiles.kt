package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources

import android.graphics.Bitmap
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Writes a loaded image to a file that can be handed to other apps. Every share gets its own sub directory of
 * [SHARE_DIRECTORY] inside the cache directory, which the FileProvider already exposes through its `cache-path`, so a
 * file another app is still reading is never overwritten by a later share. Directories older than [RETENTION_MS] are
 * deleted on the next share. The image is written as PNG, as only the decoded image is available.
 */
internal object ImageShareFiles {
    const val SHARE_DIRECTORY = "shared_images"
    private const val RETENTION_MS = 24L * 60 * 60 * 1000
    // File systems limit a name to 255 bytes; this leaves room for the extension.
    private const val MAX_BASE_NAME_BYTES = 200
    private const val FALLBACK_BASE_NAME = "image"
    private const val EXTENSION = ".png"
    private val reservedCharacters = "<>:\"|?*".toSet()

    /** Returns a file name that is safe to use as one path segment and always ends with `.png`. */
    fun fileName(displayName: String): String {
        // Keep only the last path segment, which neutralises "../" and absolute paths.
        var base = displayName.substringAfterLast('/').substringAfterLast('\\')
        base = buildString {
            base.forEach { char ->
                when {
                    Character.isISOControl(char) || char.category == CharCategory.FORMAT -> Unit
                    char in reservedCharacters -> append('_')
                    else -> append(char)
                }
            }
        }
        base = base.trim()
        // Drop the original extension, as the image is shared as PNG; a bare ".jpg" leaves no name and falls back.
        base = base.substringBeforeLast('.', missingDelimiterValue = base)
        // No leading dots (hidden files, ".."), no trailing dots or blanks.
        base = base.trim().trim('.').trim()
        while (base.toByteArray(Charsets.UTF_8).size > MAX_BASE_NAME_BYTES) {
            base = base.dropLast(1).let { if (it.isNotEmpty() && it.last().isHighSurrogate()) it.dropLast(1) else it }
        }
        // Truncation may leave a trailing dot or blank again.
        base = base.trim().trim('.').trim()
        if (base.isEmpty()) base = FALLBACK_BASE_NAME
        return base + EXTENSION
    }

    /** Writes [bitmap] as PNG to a new file below the share directory and returns the file. */
    fun write(
        cacheDirectory: File,
        displayName: String,
        bitmap: Bitmap,
        now: Long = System.currentTimeMillis(),
    ): File {
        val root = File(cacheDirectory, SHARE_DIRECTORY)
        deleteStale(root, now)
        val directory = File(root, UUID.randomUUID().toString())
        try {
            if (!directory.mkdirs()) throw IOException("Cannot create share directory")
            val target = File(directory, fileName(displayName))
            val softwareBitmap = if (bitmap.config == Bitmap.Config.HARDWARE) {
                bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: throw IOException("Cannot copy hardware bitmap")
            } else {
                bitmap
            }
            val written = target.outputStream().use { stream ->
                softwareBitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            if (!written || target.length() == 0L) throw IOException("Cannot write shared image")
            directory.setLastModified(now)
            return target
        } catch (error: Exception) {
            directory.deleteRecursively()
            throw error
        }
    }

    private fun deleteStale(root: File, now: Long) {
        root.listFiles().orEmpty().filter { now - it.lastModified() >= RETENTION_MS }.forEach { it.deleteRecursively() }
    }
}
