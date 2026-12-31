package de.tum.informatics.www1.artemis.native_app.core.common.markdown

abstract class ArtemisMarkdownTransformer {

    companion object {
        val Default = object : ArtemisMarkdownTransformer() {}
    }

    private val exerciseMarkdownPattern =
        "\\[(text|quiz|lecture|modeling|file-upload|programming)](.*?)\\(([/\\w]+)\\)\\[/\\1]".toRegex()
    private val userMarkdownPattern = "\\[user]([^\\n]*?)\\(([^()\\n]*)\\)\\[/user]".toRegex()
    private val channelMarkdownPattern = "\\[channel](.*?)\\((\\d+?)\\)\\[/channel]".toRegex()
    // Only finds the tagged span. Label and reference are split by splitLabelAndReference, because
    // both may contain parentheses and a regex cannot match balanced parentheses.
    private val lectureContentMarkdownPattern = "\\[(attachment|lecture-unit|slide)](.*?)\\[/\\1]".toRegex()
    // The label may contain escaped characters and pairs of brackets, but no other bracket. So it never starts at an
    // earlier link or bracket of the line. Possessive, so that a long label does not overflow the stack.
    private val fileUploadMessagePattern =
        "(\\!?)\\[((?:[^\\[\\]\\\\\\n]|\\\\.|\\[[^\\[\\]\\n]*+])*+)]\\((/api(/core)?/files/[\\w\\d/\\-_.\\s]+)\\)".toRegex()
    private val faqMarkdownPattern = "\\[faq]([^\\n]*?)\\(([^()\\n]*)\\)\\[/faq]".toRegex()

    fun transformMarkdown(markdown: String): String {
        return exerciseMarkdownPattern.replace(markdown) { matchResult ->
            val type = matchResult.groups[1]?.value.orEmpty()
            val title = matchResult.groups[2]?.value.orEmpty()
            val url = matchResult.groups[3]?.value.orEmpty()
            transformExerciseMarkdown(title, url, type)
        }.let {
            userMarkdownPattern.replace(it) { matchResult ->
                val fullName = matchResult.groups[1]?.value.orEmpty()
                val userName = matchResult.groups[2]?.value.orEmpty()
                transformUserMentionMarkdown(
                    text = matchResult.groups[0]?.value.orEmpty(),
                    fullName = fullName,
                    userName = userName
                )
            }
        }.let {
            channelMarkdownPattern.replace(it) { matchResult ->
                val channelName = matchResult.groups[1]?.value.orEmpty()
                val conversationId = matchResult.groups[2]?.value.orEmpty().toLongOrNull()
                    ?: return@replace matchResult.value
                transformChannelMentionMarkdown(
                    channelName = channelName,
                    conversationId = conversationId
                )
            }
        }.let {
            lectureContentMarkdownPattern.replace(it) { matchResult ->
                val type = matchResult.groups[1]?.value.orEmpty()
                val body = matchResult.groups[2]?.value.orEmpty()
                val (fileName, url) = splitLabelAndReference(body)
                    ?: return@replace matchResult.value
                transformLectureContentMarkdown(
                    type = type,
                    fileName = fileName,
                    url = url
                )
            }
        }.let {
            fileUploadMessagePattern.replace(it) { matchResult ->
                // file uploads can be images or other files represented by a link:
                // image: ![fileName](url), file: [fileName](url)
                val isImage = matchResult.groups[1]?.value.orEmpty() == "!"
                val fileName = matchResult.groups[2]?.value.orEmpty()
                val filePath = matchResult.groups[3]?.value.orEmpty()
                transformFileUploadMessageMarkdown(
                    isImage = isImage,
                    fileName = fileName,
                    filePath = filePath
                )
            }
        }.let {
            faqMarkdownPattern.replace(it) { matchResult ->
                val title = matchResult.groups[1]?.value.orEmpty()
                val url = matchResult.groups[2]?.value.orEmpty()
                transformFaqMarkdown(title, url)
            }
        }
    }

    /**
     * Splits `label(reference)` into label and reference. The reference is the LAST parenthesised group
     * that ends the body (the body ends right before the closing tag). Parentheses are matched in a
     * balanced way from the end, so labels like `Intro (Part 1) Slide 3` and references like
     * `attachment-unit/8/intro(draft).pdf` both work. Returns null if the body does not end in a
     * balanced, non-empty `(...)` group.
     */
    private fun splitLabelAndReference(body: String): Pair<String, String>? {
        if (!body.endsWith(')')) return null
        var depth = 0
        for (i in body.indices.reversed()) {
            when (body[i]) {
                ')' -> depth++
                '(' -> {
                    depth--
                    if (depth == 0) {
                        val reference = body.substring(i + 1, body.length - 1)
                        return if (reference.isEmpty()) null else body.substring(0, i) to reference
                    }
                }
            }
        }
        return null
    }

    protected open fun transformExerciseMarkdown(
        title: String,
        url: String,
        type: String
    ): String = "$type: $title"

    protected open fun transformUserMentionMarkdown(
        text: String,
        fullName: String,
        userName: String
    ): String = "@$userName"

    protected open fun transformChannelMentionMarkdown(
        channelName: String,
        conversationId: Long
    ): String = "#$channelName"

    protected open fun transformLectureContentMarkdown(
        type: String,
        fileName: String,
        url: String
    ): String = "$type: $fileName"

    protected open fun transformFileUploadMessageMarkdown(
        isImage: Boolean,
        fileName: String,
        filePath: String
    ): String = fileName

    protected open fun transformFaqMarkdown(
        title: String,
        url: String
    ): String = "FAQ: $title"
}
