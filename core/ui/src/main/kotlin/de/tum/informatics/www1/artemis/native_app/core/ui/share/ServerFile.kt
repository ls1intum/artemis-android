package de.tum.informatics.www1.artemis.native_app.core.ui.share

import de.tum.informatics.www1.artemis.native_app.core.ui.media.sameMediaOrigin
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * A file of the configured server, recognised by its url.
 *
 * @property url the canonical url, which is the one to request.
 */
data class ServerFile(
    val url: String,
    val kind: Kind
) {

    enum class Kind {
        /** Uploaded to a conversation. */
        CONVERSATION_UPLOAD,

        /** Uploaded in a markdown editor. FAQs, problem statements and older messages share this endpoint. */
        MARKDOWN_FILE,

        /** A lecture attachment, the file of a lecture unit or one of its slides. */
        LECTURE_FILE
    }

    /**
     * The notice before sharing the file, if [surroundings] is the one of the place that shows it.
     */
    fun shareNotice(surroundings: ShareNotice): ShareNotice = when (kind) {
        Kind.CONVERSATION_UPLOAD -> surroundings
        Kind.MARKDOWN_FILE, Kind.LECTURE_FILE -> ShareNotice.COPYRIGHT
    }

    companion object {

        /**
         * Returns null if [url] is no file of one of the known kinds on the server. The url is parsed as OkHttp
         * requests it, which resolves dot segments, so that no other endpoint of the server can pass as a file.
         */
        fun of(url: String, serverUrl: String): ServerFile? {
            val target = url.toHttpUrlOrNull() ?: return null
            val server = serverUrl.toHttpUrlOrNull() ?: return null
            if (!sameMediaOrigin(serverUrl, url) || !sameMediaOrigin(serverUrl, target.toString())) return null

            val path = filePath(target, server) ?: return null
            // An encoded slash would hide further segments from the checks below
            if (path.any { it.isEmpty() || '/' in it || '\\' in it }) return null
            val kind = kindOf(path) ?: return null
            return ServerFile(target.toString(), kind)
        }

        /** The path segments below the file endpoint, which older messages link without `core`. */
        private fun filePath(target: HttpUrl, server: HttpUrl): List<String>? {
            val base = server.pathSegments.filter { it.isNotEmpty() }
            return listOf(base + listOf("api", "core", "files"), base + listOf("api", "files"))
                .firstOrNull { target.pathSegments.take(it.size) == it }
                ?.let { target.pathSegments.drop(it.size) }
        }

        private fun kindOf(path: List<String>): Kind? = when {
            path.size == 5 && path[0] == "courses" && isId(path[1]) && path[2] == "conversations" && isId(path[3]) ->
                Kind.CONVERSATION_UPLOAD

            path.size == 2 && path[0] == "markdown" -> Kind.MARKDOWN_FILE

            path.size >= 2 && (path[0] == "attachments" || path[0] == "slides") -> Kind.LECTURE_FILE

            path.size >= 4 && path[0] == "courses" && isId(path[1]) && path[2] == "attachment-video-units" ->
                Kind.LECTURE_FILE

            else -> null
        }

        private fun isId(segment: String): Boolean = segment.isNotEmpty() && segment.all { it in '0'..'9' }
    }
}
