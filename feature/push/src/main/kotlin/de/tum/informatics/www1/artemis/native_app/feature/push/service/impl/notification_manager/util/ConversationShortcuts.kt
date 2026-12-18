package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import io.ktor.http.Url
import java.security.MessageDigest

/**
 * Tells the notifications and shortcuts of different accounts and servers apart, the same ids of courses and
 * conversations exist on every server. It is hashed, so that neither the user id nor the server appears in the ids
 * that the system stores and shows to other apps, e.g. launchers.
 */
fun notificationAccountScope(accountId: Long, serverUrl: String): String {
    val serverHost = Url(serverUrl).host
    val digest = MessageDigest.getInstance("SHA-256").digest("$accountId@$serverHost".toByteArray(Charsets.UTF_8))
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
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deeplink))
            // Explicit, so that no other app can receive the tap on the shortcut.
            .setClassName(context, NotificationTargetManager.MAIN_ACTIVITY_CLASS_NAME)
        // A thread would title the shortcut as a reply, the shortcut stands for the whole conversation.
        val conversation = communication.copy(kind = PushCommunicationKind.CONVERSATION)

        val shortcut = ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(CommunicationNotificationText.conversationTitle(context, conversation))
            .setIntent(intent)
            .setIcon(participants.icon)
            .setPersons(participants.people.toTypedArray())
            .setLongLived(true)
            .setLocusId(LocusIdCompat(id))
            .build()
        publisher.push(shortcut)
        return id
    }

    fun remove(accountScope: String, courseId: Long, conversationId: Long) {
        publisher.remove(listOf(shortcutId(accountScope, courseId, conversationId)))
    }

    fun removeAll() {
        publisher.removeAll()
    }
}
