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
import org.commonmark.node.Code
import org.commonmark.node.HtmlBlock
import org.commonmark.node.SoftLineBreak

/**
 * Builds the texts that are shown in communication push notifications.
 */
internal object CommunicationNotificationText {

    /**
     * Notifications cannot render markdown, so the message is converted to the text a user would see
     * in the app: Artemis specific references are resolved first, then the markdown markup is removed.
     */
    fun toPlainText(markdown: String, markwon: Markwon): String {
        val transformed = NotificationMarkdownTransformer.transformMarkdown(markdown)
        // Rendering is serialized, notifications can be built concurrently (push messages and reply workers).
        // parse and render are called directly, because toMarkdown falls back to the raw input for an empty result.
        val rendered = synchronized(this) {
            markwon.render(markwon.parse(transformed))
        }
        return rendered.toString().trim()
    }

    /**
     * Shows user mentions with the full name, as the conversation does, instead of the login.
     * The name is escaped, so markdown characters in it are shown as text and cannot join the following text.
     */
    private object NotificationMarkdownTransformer : ArtemisMarkdownTransformer() {
        private val markdownPunctuation = Regex("""[\\`*_{}\[\]()<>#+\-.!|~&]""")

        override fun transformUserMentionMarkdown(text: String, fullName: String, userName: String): String {
            val name = fullName.ifBlank { userName }
            return "@" + name.replace(markdownPunctuation) { "\\" + it.value }
        }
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

    fun conversationTitle(context: Context, communication: PushCommunicationEntity): String {
        val isAnnouncement =
            communication.notificationType == StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION
        val containerTitle = if (isAnnouncement) {
            context.getString(R.string.push_notification_title_newAnnouncement)
        } else {
            communication.containerTitle
        }

        // A mention in a top-level message is not a reply, only the notifications of threads are titled as replies.
        val isThread = communication.kind == PushCommunicationKind.THREAD
        if (isThread) {
            return context.getString(
                R.string.conversation_title_conversation_thread,
                communication.courseTitle,
                containerTitle
            )
        }

        // In a direct message the conversation name is the other participant, who is also shown as the
        // sender of every message. Repeating the name in the title adds no information.
        if (communication.conversationType == CommunicationNotificationConversationType.ONE_TO_ONE_CHAT) {
            return communication.courseTitle
        }

        return context.getString(
            R.string.conversation_title_conversation,
            communication.courseTitle,
            containerTitle
        )
    }
}
