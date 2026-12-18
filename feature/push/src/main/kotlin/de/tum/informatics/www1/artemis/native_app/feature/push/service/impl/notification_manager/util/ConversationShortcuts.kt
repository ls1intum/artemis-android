package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.content.Intent
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import io.ktor.http.Url
import java.security.MessageDigest

/**
 * Tells the notifications and shortcuts of different accounts and servers apart, the same ids of courses and
 * conversations exist on every server. It is hashed, so that neither the user nor the server appears in the ids that
 * the system stores and shows to other apps, e.g. launchers. The username comes with the login, unlike the account
 * id, which is only known once the account was loaded.
 */
fun notificationAccountScope(username: String, serverUrl: String): String {
    val serverHost = Url(serverUrl).host
    val digest = MessageDigest.getInstance("SHA-256").digest("$username@$serverHost".toByteArray(Charsets.UTF_8))
    return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }.take(16)
}

/**
 * The long-lived shortcuts that let Android show the notifications of a conversation as a conversation. The system
 * keeps the settings of the user for a conversation, e.g. its priority, on its shortcut.
 */
internal class ConversationShortcuts(
    private val context: Context,
    private val publisher: ShortcutPublisher
) {

    fun shortcutId(accountScope: String, courseId: Long, conversationId: Long): String =
        "conversation-$accountScope-$courseId-$conversationId"

    /**
     * Publishes the shortcut of the conversation of the communication, also for a thread, which belongs to its
     * conversation.
     * @return the id of the shortcut.
     */
    fun publish(
        communication: PushCommunicationEntity,
        participants: ConversationParticipants,
        accountScope: String
    ): String {
        val target = communication.target
        val id = shortcutId(accountScope, target.courseId, target.conversationId)
        val deeplink = CommunicationDeeplinks.ToCourseCommunication.inAppLink(target.courseId, target.conversationId)
        val intent = Intent(Intent.ACTION_VIEW, deeplink.toUri())
            // Explicit, so that no other app can receive the tap on the shortcut.
            .setClassName(context, NotificationTargetManager.MAIN_ACTIVITY_CLASS_NAME)

        val builder = ShortcutInfoCompat.Builder(context, id)
        val otherPersonName = if (communication.conversationType == CommunicationNotificationConversationType.ONE_TO_ONE_CHAT) {
            otherPersonName(communication, participants)
        } else {
            null
        }
        if (otherPersonName != null) {
            // The system lists conversations by their label, the title of a direct message would only name the course.
            builder.setShortLabel(otherPersonName)
            builder.setLongLabel(
                context.getString(R.string.conversation_shortcut_long_label_one_to_one, otherPersonName, communication.courseTitle)
            )
        } else {
            // A thread would title the shortcut as a reply, the shortcut stands for the whole conversation.
            val conversation = communication.copy(kind = PushCommunicationKind.CONVERSATION)
            builder.setShortLabel(CommunicationNotificationText.conversationTitle(context, conversation))
        }

        val shortcut = builder
            .setIntent(intent)
            .setIcon(participants.icon)
            .setPersons(participants.people.toTypedArray())
            .setLongLived(true)
            .setLocusId(LocusIdCompat(id))
            .build()
        publisher.push(shortcut)
        return id
    }

    /**
     * The stored conversation name of a direct message is the other person, the sender is the fallback.
     * @return null if neither is known, then the course titles the shortcut.
     */
    private fun otherPersonName(
        communication: PushCommunicationEntity,
        participants: ConversationParticipants
    ): String? = communication.containerTitle?.takeIf { it.isNotBlank() }
        ?: participants.people.singleOrNull()?.name?.toString()?.takeIf { it.isNotBlank() }

    fun remove(accountScope: String, courseId: Long, conversationId: Long) {
        publisher.remove(listOf(shortcutId(accountScope, courseId, conversationId)))
    }

    fun removeAll() {
        publisher.removeAll()
    }
}
