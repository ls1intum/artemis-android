package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share

import java.net.URI
import java.net.URISyntaxException

/**
 * Recognises a shared link to a page of the signed in server that the composer's # picker can reference, so that the
 * link can be appended as that reference instead of as a plain URL.
 */
object ArtemisShareLink {

    private val ID = Regex("[0-9]{1,19}")

    private const val COURSES = "courses"

    /**
     * What a shared link points at, each in the course [courseId].
     */
    sealed interface Target {
        val courseId: Long

        data class Exercise(
            override val courseId: Long,
            val exerciseId: Long
        ) : Target

        data class Lecture(
            override val courseId: Long,
            val lectureId: Long
        ) : Target

        data class Faq(
            override val courseId: Long,
            val faqId: Long
        ) : Target

        data class Channel(
            override val courseId: Long,
            val conversationId: Long
        ) : Target
    }

    /**
     * @param text the shared text, which must be nothing but the link apart from surrounding whitespace.
     * @param serverUrl the server the share was made with. The link must have its scheme, host and port and lie below
     * its path.
     * @return null if [text] is not exactly such a link, or the link points at a page that has no reference, e.g. with a
     * further path segment, a query parameter that is not known or a fragment.
     */
    fun parse(text: String, serverUrl: String): Target? {
        val link = parseUri(text.trim()) ?: return null
        val server = parseUri(serverUrl) ?: return null
        if (!isOnServer(link, server)) return null
        if (link.rawUserInfo != null || link.rawFragment != null) return null

        val serverPath = server.rawPath.orEmpty().removeSuffix("/")
        val path = link.rawPath.orEmpty()
        if (!path.startsWith("$serverPath/")) return null
        val segments = path.removePrefix("$serverPath/").removeSuffix("/").split("/")
        if (segments.size < 3 || segments[0] != COURSES) return null
        val courseId = parseId(segments[1]) ?: return null
        val query = link.rawQuery

        return when {
            segments.size == 4 && segments[2] == "exercises" && query == null ->
                parseId(segments[3])?.let { Target.Exercise(courseId, it) }
            segments.size == 4 && segments[2] == "lectures" && query == null ->
                parseId(segments[3])?.let { Target.Lecture(courseId, it) }
            segments.size == 3 && segments[2] == "faq" ->
                parseSingleId(query, "faqId")?.let { Target.Faq(courseId, it) }
            segments.size == 3 && (segments[2] == "communication" || segments[2] == "messages") ->
                parseSingleId(query, "conversationId")?.let { Target.Channel(courseId, it) }
            else -> null
        }
    }

    private fun parseUri(text: String): URI? = try {
        URI(text)
    } catch (_: URISyntaxException) {
        null
    }

    private fun isOnServer(link: URI, server: URI): Boolean {
        val scheme = server.scheme ?: return false
        val host = server.host ?: return false
        return scheme.equals(link.scheme, ignoreCase = true) &&
            host.equals(link.host, ignoreCase = true) &&
            effectivePort(link) == effectivePort(server)
    }

    private fun effectivePort(uri: URI): Int = when {
        uri.port != -1 -> uri.port
        uri.scheme.equals("https", ignoreCase = true) -> 443
        uri.scheme.equals("http", ignoreCase = true) -> 80
        else -> -1
    }

    /**
     * @return the id if [query] is exactly one parameter [name] with an id as its value.
     */
    private fun parseSingleId(query: String?, name: String): Long? {
        val parameter = query?.split("&")?.singleOrNull() ?: return null
        val value = parameter.split("=").takeIf { it.size == 2 && it[0] == name }?.get(1) ?: return null
        return parseId(value)
    }

    /**
     * @return the id if [text] is a positive decimal of at most 19 digits that fits a Long.
     */
    private fun parseId(text: String): Long? =
        text.takeIf { ID.matches(it) }?.toLongOrNull()?.takeIf { it > 0 }
}
