package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import de.tum.informatics.www1.artemis.native_app.core.common.markdown.ArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ArtemisWebLinks
import org.commonmark.internal.util.Escaping

/**
 * Turns the markdown of a post into readable text to share out of the app: Artemis references become their title
 * followed by their web link, mentions become `@Full Name` and markdown links become `label (url)`. Escaped characters
 * and entities become the characters that the message shows, `\_` becomes `_`, also in urls. All other markdown stays as
 * it is, and code spans and fenced code blocks stay unchanged. Without a server url there
 * are no web links, so references and uploaded files become their title only. Use one instance per text, as it
 * collects the web links of the references it emits.
 */
class ShareTextArtemisMarkdownTransformer(
    private val serverUrl: String,
    private val courseId: Long
) : ArtemisMarkdownTransformer() {

    // Fenced code blocks (groups 1 and 2) and code spans (groups 3 and 4) are matched first and kept as they are. An
    // escaped character (group 5) is matched before links, so that an escaped bracket or backtick starts neither.
    // Markdown links (groups 6 and 7) allow one level of nested parentheses in the url, as in
    // https://en.wikipedia.org/wiki/Foo_(bar)
    // The text comes from other users: the alternatives of a repeated group never match the same character, and the
    // groups are repeated possessively, so that long texts neither take exponential time nor overflow the stack.
    private val codeOrMarkdownLinkPattern = Regex(
        "(^ {0,3}(`{3,}|~{3,})[^\\n]*\\n[\\s\\S]*?(?:^ {0,3}\\2[`~]*[ \\t]*$|\\z))" +
            "|((?<!`)(`+)(?!`)[\\s\\S]*?(?<!`)\\4(?!`))" +
            "|(\\\\$ESCAPABLE)" +
            "|!?\\[((?:[^\\]\\\\\\n]|\\\\.)*+)]" +
            "\\(((?:$URL_CHARACTER|\\((?:$URL_CHARACTER)*+\\))++)\\)",
        RegexOption.MULTILINE
    )

    private val emittedReferenceWebUrls = mutableListOf<String>()

    /**
     * The distinct web links of the exercise, lecture, FAQ and channel references of the last [toShareText] call,
     * in order of appearance. Uploaded files and lecture content are not included.
     */
    var referenceWebUrls: List<String> = emptyList()
        private set

    fun toShareText(markdown: String): String {
        emittedReferenceWebUrls.clear()
        val transformed = transformMarkdown(markdown)
        val text = buildString {
            var end = 0
            for (matchResult in codeOrMarkdownLinkPattern.findAll(transformed)) {
                append(unescape(transformed.substring(end, matchResult.range.first)))
                append(shareTextOf(matchResult))
                end = matchResult.range.last + 1
            }
            append(unescape(transformed.substring(end)))
        }
        referenceWebUrls = emittedReferenceWebUrls
            .distinct()
            .sortedBy { url -> text.indexOf("($url)") }
        return text
    }

    private fun shareTextOf(matchResult: MatchResult): String {
        if (matchResult.groups[1] != null || matchResult.groups[3] != null) return matchResult.value
        if (matchResult.groups[5] != null) return unescape(matchResult.value)
        val label = unescape(matchResult.groups[6]?.value.orEmpty())
        val url = unescape(matchResult.groups[7]?.value.orEmpty())
        return if (label.isBlank() || label == url) url else "$label ($url)"
    }

    // The decoder of Markwon, so that the text is the one that the message shows
    private fun unescape(markdown: String): String = Escaping.unescapeString(markdown)

    override fun transformExerciseMarkdown(title: String, url: String, type: String): String =
        withReferenceWebUrl(title, ArtemisWebLinks.relativePath(serverUrl, url))

    override fun transformUserMentionMarkdown(text: String, fullName: String, userName: String): String =
        "@$fullName"

    override fun transformChannelMentionMarkdown(channelName: String, conversationId: Long): String =
        withReferenceWebUrl("#$channelName", ArtemisWebLinks.conversation(serverUrl, courseId, conversationId))

    override fun transformLectureContentMarkdown(type: String, fileName: String, url: String): String = fileName

    // The path may contain spaces, which would end the link in the shared text
    override fun transformFileUploadMessageMarkdown(isImage: Boolean, fileName: String, filePath: String): String {
        if (serverUrl.isBlank()) return fileName
        return "$fileName (${ArtemisWebLinks.relativePath(serverUrl, filePath.replace(" ", "%20"))})"
    }

    override fun transformFaqMarkdown(title: String, url: String): String =
        withReferenceWebUrl(title, ArtemisWebLinks.relativePath(serverUrl, url))

    private fun withReferenceWebUrl(label: String, webUrl: String): String {
        if (serverUrl.isBlank()) return label
        emittedReferenceWebUrls += webUrl
        return "$label ($webUrl)"
    }

    private companion object {
        // The ASCII punctuation, which \p{Punct} does not fully contain on Android
        const val ESCAPABLE = "[!-/:-@\\[-`{-~]"

        // An escaped character, a single backslash or any other character except parentheses
        const val URL_CHARACTER = "[^()\\s\\\\]|\\\\$ESCAPABLE?+"
    }
}
