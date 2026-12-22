package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import de.tum.informatics.www1.artemis.native_app.core.common.markdown.ArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ArtemisWebLinks

/**
 * Turns the markdown of a post into readable text to share out of the app: Artemis references become their title
 * followed by their web link, mentions become `@Full Name` and markdown links become `label (url)`. All other
 * markdown stays as it is. Use one instance per text, as it collects the web links of the references it emits.
 */
class ShareTextArtemisMarkdownTransformer(
    private val serverUrl: String,
    private val courseId: Long
) : ArtemisMarkdownTransformer() {

    // One level of nested parentheses in the url, as in https://en.wikipedia.org/wiki/Foo_(bar)
    private val markdownLinkPattern = "!?\\[([^\\]\\n]*)]\\(((?:[^()\\s]|\\([^()\\s]*\\))+)\\)".toRegex()

    private val emittedReferenceWebUrls = mutableListOf<String>()

    /**
     * The distinct web links of the exercise, lecture, FAQ and channel references of the last [toShareText] call,
     * in order of appearance. Uploaded files and lecture content are not included.
     */
    var referenceWebUrls: List<String> = emptyList()
        private set

    fun toShareText(markdown: String): String {
        emittedReferenceWebUrls.clear()
        val text = markdownLinkPattern.replace(transformMarkdown(markdown)) { matchResult ->
            val label = matchResult.groups[1]?.value.orEmpty()
            val url = matchResult.groups[2]?.value.orEmpty()
            if (label.isBlank() || label == url) url else "$label ($url)"
        }
        referenceWebUrls = emittedReferenceWebUrls
            .distinct()
            .sortedBy { url -> text.indexOf("($url)") }
        return text
    }

    override fun transformExerciseMarkdown(title: String, url: String, type: String): String =
        withReferenceWebUrl(title, ArtemisWebLinks.relativePath(serverUrl, url))

    override fun transformUserMentionMarkdown(text: String, fullName: String, userName: String): String =
        "@$fullName"

    override fun transformChannelMentionMarkdown(channelName: String, conversationId: Long): String =
        withReferenceWebUrl("#$channelName", ArtemisWebLinks.conversation(serverUrl, courseId, conversationId))

    override fun transformLectureContentMarkdown(type: String, fileName: String, url: String): String = fileName

    override fun transformFileUploadMessageMarkdown(isImage: Boolean, fileName: String, filePath: String): String =
        "$fileName (${ArtemisWebLinks.relativePath(serverUrl, filePath)})"

    override fun transformFaqMarkdown(title: String, url: String): String =
        withReferenceWebUrl(title, ArtemisWebLinks.relativePath(serverUrl, url))

    private fun withReferenceWebUrl(label: String, webUrl: String): String {
        emittedReferenceWebUrls += webUrl
        return "$label ($webUrl)"
    }
}
