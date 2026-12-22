package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import androidx.core.text.HtmlCompat
import de.tum.informatics.www1.artemis.native_app.core.common.markdown.ArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.Markwon
import io.noties.markwon.MarkwonVisitor
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.Code
import org.commonmark.node.HtmlBlock
import org.commonmark.node.Image
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.SoftLineBreak

/**
 * Builds the texts that are shown in communication push notifications.
 */
internal object CommunicationNotificationText {

    /**
     * Notifications cannot render markdown, so the message is converted to the text a user would see
     * in the app: Artemis specific references are resolved first, then the markdown markup is removed.
     * @param shownImagePath the path of the image the message shows, as [firstImagePath] returned it. Its description is
     * left out, the image is shown instead.
     */
    fun toPlainText(markdown: String, markwon: Markwon, shownImagePath: String? = null): String {
        val transformer = NotificationMarkdownTransformer(shownImagePath)
        val transformed = transformer.transformMarkdown(markdown)
        // Rendering is serialized, notifications can be built concurrently (push messages and reply workers).
        // parse and render are called directly, because toMarkdown falls back to the raw input for an empty result.
        val rendered = synchronized(this) {
            val document = markwon.parse(transformed)
            // Only an image the parser reads as one is left out, not text that looks like one, e.g. in code.
            if (shownImagePath != null) {
                firstImage(document)?.takeIf { image -> image.destination == shownImagePath }?.unlink()
            }
            markwon.render(document)
        }
        return rendered.toString().trim()
    }

    /**
     * Shows user mentions with the full name, as the conversation does, instead of the login.
     * The name is escaped, so markdown characters in it are shown as text and cannot join the following text.
     */
    private class NotificationMarkdownTransformer(private val shownImagePath: String?) : ArtemisMarkdownTransformer() {
        /**
         * An uploaded file is shown by its name. An upload that may be the shown image keeps its markdown, so that the
         * parser decides whether it is an image: one whose markdown is exactly one image of that path, a name with
         * brackets means the pattern took in more.
         */
        override fun transformFileUploadMessageMarkdown(isImage: Boolean, fileName: String, filePath: String): String {
            val isExactlyOneImage = fileName.none { it == '[' || it == ']' || it == '`' || it == '\n' }
            return if (isImage && filePath == shownImagePath && isExactlyOneImage) "![$fileName]($filePath)" else fileName
        }

        private val markdownPunctuation = Regex("""[\\`*_{}\[\]()<>#+\-.!|~&]""")

        override fun transformUserMentionMarkdown(text: String, fullName: String, userName: String): String {
            val name = fullName.ifBlank { userName }
            return "@" + name.replace(markdownPunctuation) { "\\" + it.value }
        }
    }

    /**
     * @return the address of the first image of the message as it is written in the markdown, null if it has none.
     */
    fun firstImagePath(markdown: String, markwon: Markwon): String? {
        val document = synchronized(this) { markwon.parse(markdown) }
        return firstImage(document)?.destination
    }

    /**
     * @return the address of the first link of the message to a pdf of the files of the server as it is written in the
     * markdown, null if it has none. An image is no link, a link in code is text.
     */
    fun firstPdfPath(markdown: String, markwon: Markwon): String? {
        val document = synchronized(this) { markwon.parse(markdown) }
        var first: String? = null
        document.accept(object : AbstractVisitor() {
            override fun visit(link: Link) {
                val destination = link.destination.orEmpty()
                val path = destination.substringBefore('?').substringBefore('#')
                val isPdf = destination.startsWith(FILES_PATH) && path.endsWith(PDF_EXTENSION, ignoreCase = true)
                if (first == null && isPdf) first = destination
            }
        })
        return first
    }

    private const val FILES_PATH = "/api/core/files/"

    private const val PDF_EXTENSION = ".pdf"

    /**
     * @return the first image with a destination.
     */
    private fun firstImage(document: Node): Image? {
        var first: Image? = null
        document.accept(object : AbstractVisitor() {
            override fun visit(image: Image) {
                if (first == null && !image.destination.isNullOrBlank()) first = image
            }
        })
        return first
    }

    /**
     * Creates a renderer that only produces text: core markdown without images, tables or html styling.
     */
    fun createPlainTextMarkwon(context: Context): Markwon = Markwon.builder(context)
        .usePlugin(PlainTextPlugin)
        .build()

    private object PlainTextPlugin : AbstractMarkwonPlugin() {
        override fun configureVisitor(builder: MarkwonVisitor.Builder) {
            builder
                // The default renderer pads inline code with non-breaking spaces for its background.
                .on(Code::class.java) { visitor, code -> visitor.builder().append(code.literal) }
                // Keep line breaks of the message instead of joining the lines with a space.
                .on(SoftLineBreak::class.java) { visitor, _ -> visitor.builder().append('\n') }
                // The default renderer skips html blocks entirely, keep their text without the tags.
                .on(HtmlBlock::class.java) { visitor, htmlBlock ->
                    visitor.ensureNewLine()
                    val text = HtmlCompat.fromHtml(htmlBlock.literal, HtmlCompat.FROM_HTML_MODE_COMPACT)
                    visitor.builder().append(text.toString().trim())
                    if (visitor.hasNext(htmlBlock)) {
                        visitor.forceNewLine()
                    }
                }
        }
    }

    /**
     * The title of a notification names only its conversation, the course is in the header of the group of its course
     * and Android shows the sender of each message itself: "Announcement", the other person of a one-to-one chat,
     * "Group chat" instead of the list of its members, else the channel. A thread is titled as a reply to it.
     * @param conversation the stored communication of the conversation of a thread, whose push carries no conversation
     * type, null if there is none.
     */
    /**
     * The title on a lock screen that hides sensitive content: who wrote in which conversation, never the message or
     * the course. A direct message is named as such, so that the title does not name the sender twice. A channel without
     * name is a "Conversation", not the course as in the title of the notification. Without a sender, e.g. for a hint
     * about a conversation, only the conversation is named.
     */
    fun publicTitle(
        context: Context,
        communication: PushCommunicationEntity,
        conversation: PushCommunicationEntity?,
        sender: CharSequence?
    ): String {
        val shown = conversation ?: communication
        val isThread = communication.kind == PushCommunicationKind.THREAD
        val name = publicConversationName(context, shown)
        val title = if (isThread) context.getString(R.string.conversation_title_thread, name) else name
        if (sender.isNullOrBlank()) return title
        if (!isThread && shown.notificationType == StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION) {
            return context.getString(R.string.public_title_announcement, sender)
        }
        return context.getString(R.string.public_title_message, sender, title)
    }

    private fun publicConversationName(context: Context, communication: PushCommunicationEntity): String {
        if (communication.notificationType == StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION) {
            return context.getString(R.string.conversation_title_announcement)
        }
        return when (communication.conversationType) {
            CommunicationNotificationConversationType.ONE_TO_ONE_CHAT -> context.getString(R.string.conversation_title_direct_message)
            CommunicationNotificationConversationType.GROUP_CHAT -> context.getString(R.string.conversation_title_group_chat)
            CommunicationNotificationConversationType.CHANNEL, null -> communication.containerTitle?.takeIf { it.isNotBlank() }
                ?: context.getString(R.string.public_title_conversation)
        }
    }

    fun conversationTitle(
        context: Context,
        communication: PushCommunicationEntity,
        participants: ConversationParticipants,
        conversation: PushCommunicationEntity? = null
    ): String {
        val title = conversationName(context, conversation ?: communication, participants)
        if (communication.kind == PushCommunicationKind.THREAD) {
            return context.getString(R.string.conversation_title_thread, title)
        }
        return title
    }

    private fun conversationName(
        context: Context,
        communication: PushCommunicationEntity,
        participants: ConversationParticipants
    ): String {
        if (communication.notificationType == StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION) {
            return context.getString(R.string.conversation_title_announcement)
        }
        return when (communication.conversationType) {
            CommunicationNotificationConversationType.ONE_TO_ONE_CHAT -> otherPersonName(communication, participants)
                ?: context.getString(R.string.conversation_title_direct_message)

            CommunicationNotificationConversationType.GROUP_CHAT -> context.getString(R.string.conversation_title_group_chat)

            CommunicationNotificationConversationType.CHANNEL,
            null -> communication.containerTitle?.takeIf { it.isNotBlank() } ?: communication.courseTitle
        }
    }

    /**
     * The stored conversation name of a direct message is the other person, the sender is the fallback.
     */
    private fun otherPersonName(
        communication: PushCommunicationEntity,
        participants: ConversationParticipants
    ): String? = communication.containerTitle?.takeIf { it.isNotBlank() }
        ?: participants.people.singleOrNull()?.name?.toString()?.takeIf { it.isNotBlank() }
}
