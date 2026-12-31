package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf

import java.io.File
import java.io.IOException

/**
 * Prepares the copy of a cached PDF, or of another downloaded file, that is handed to other apps. The cache names its files by a
 * hash, so the receiving app would show the hash instead of the document name. Each share gets a
 * copy named after the (sanitised) display name inside [SHARE_DIRECTORY], a sub directory of the
 * cache directory, which the FileProvider already exposes through its `cache-path`. Copies are
 * grouped by source file so that equal display names of different documents cannot collide, and
 * groups older than [RETENTION_MS] are deleted on the next share.
 */
internal object PdfShareFiles {
    const val SHARE_DIRECTORY = "lecture-pdf-shares"
    private const val RETENTION_MS = 24L * 60 * 60 * 1000
    // File systems limit a name to 255 bytes; this leaves room for the extension.
    private const val MAX_BASE_NAME_BYTES = 200
    private const val FALLBACK_BASE_NAME = "document"
    private val reservedCharacters = "<>:\"|?*".toSet()

    /** Returns a file name that is safe to use as one path segment and always ends with [extension], unless it is empty. */
    fun sanitizeFileName(displayName: String, extension: String = "pdf"): String {
        val suffix = if (extension.isEmpty()) "" else ".$extension"
        // Keep only the last path segment, which neutralises "../" and absolute paths.
        var base = displayName.substringAfterLast('/').substringAfterLast('\\')
        base = buildString {
            base.forEachIndexed { index, char ->
                when {
                    Character.isISOControl(char) || char.category == CharCategory.FORMAT -> Unit
                    char in reservedCharacters -> append('_')
                    // An unpaired surrogate has no UTF-8 encoding, so its length on disk would differ
                    // from the byte count below.
                    char.isHighSurrogate() && base.getOrNull(index + 1)?.isLowSurrogate() != true -> append('_')
                    char.isLowSurrogate() && base.getOrNull(index - 1)?.isHighSurrogate() != true -> append('_')
                    else -> append(char)
                }
            }
        }
        base = base.trim()
        if (base.endsWith(suffix, ignoreCase = true)) base = base.dropLast(suffix.length)
        // No leading dots (hidden files, ".."), no trailing dots or blanks.
        base = base.trim().trim('.').trim()
        // Every char takes at least one byte, so cutting to the byte limit in chars first keeps the loop short.
        if (base.length > MAX_BASE_NAME_BYTES) base = base.take(MAX_BASE_NAME_BYTES).dropLastHighSurrogate()
        while (base.toByteArray(Charsets.UTF_8).size > MAX_BASE_NAME_BYTES) {
            base = base.dropLast(1).dropLastHighSurrogate()
        }
        // Truncation may leave a trailing dot or blank again.
        base = base.trim().trim('.').trim()
        if (base.isEmpty()) base = FALLBACK_BASE_NAME
        return base + suffix
    }

    private fun String.dropLastHighSurrogate(): String =
        if (lastOrNull()?.isHighSurrogate() == true) dropLast(1) else this

    /**
     * Copies [source] to a display-named file with [extension] below the share directory and returns the copy. [copy]
     * exists for tests.
     */
    fun prepare(
        cacheDirectory: File,
        source: File,
        displayName: String,
        now: Long = System.currentTimeMillis(),
        extension: String = "pdf",
        copy: (File, File) -> Unit = { from, to -> from.copyTo(to, overwrite = true) },
    ): File {
        val root = File(cacheDirectory, SHARE_DIRECTORY)
        deleteStale(root, now)
        val group = File(root, source.nameWithoutExtension.filter { it.isLetterOrDigit() }.ifEmpty { "file" })
        check(group.mkdirs() || group.isDirectory) { "Cannot create share directory" }
        val target = File(group, sanitizeFileName(displayName, extension))
        check(target.canonicalFile.parentFile == group.canonicalFile) { "Unsafe share file name" }
        // Copy next to the target and move it into place only when complete, so a failed copy neither leaves a partial
        // file nor removes the copy an earlier share handed out. Each preparation has its own partial file, as a copy
        // abandoned by a left reader may still be running.
        val partial = File.createTempFile("share", ".partial", group)
        try {
            copy(source, partial)
            if (!partial.renameTo(target)) throw IOException("Cannot move the shared copy into place")
        } catch (error: Exception) {
            partial.delete()
            throw error
        }
        target.setLastModified(now)
        group.setLastModified(now)
        return target
    }

    private fun deleteStale(root: File, now: Long) {
        root.listFiles().orEmpty().filter { now - it.lastModified() >= RETENTION_MS }.forEach { it.deleteRecursively() }
    }
}
