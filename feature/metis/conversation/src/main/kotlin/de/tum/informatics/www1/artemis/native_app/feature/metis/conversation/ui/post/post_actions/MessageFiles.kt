package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.PostArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ServerFile
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * An uploaded file of a message.
 *
 * @property name the name shown in the message, or the one in the url if it shows none.
 */
data class MessageFile(
    val file: ServerFile,
    val name: String,
    val isImage: Boolean
)

/**
 * Finds the uploaded files of a message in what is rendered of it, to offer them in the message menu. Files of
 * lectures are not listed.
 */
internal object MessageFiles {

    fun find(markdown: String, serverUrl: String, courseId: Long): List<MessageFile> {
        val renderedMarkdown = PostArtemisMarkdownTransformer(serverUrl.trimEnd('/'), courseId).transformMarkdown(markdown)

        return RenderedLinks.find(renderedMarkdown)
            .mapNotNull { link ->
                val file = ServerFile.of(link.url, serverUrl) ?: return@mapNotNull null
                if (file.kind == ServerFile.Kind.LECTURE_FILE) return@mapNotNull null
                MessageFile(
                    file = file,
                    name = link.label.ifBlank { file.url.toHttpUrl().pathSegments.last() },
                    isImage = link.isImage
                )
            }
            .distinctBy { it.file.url }
    }
}
