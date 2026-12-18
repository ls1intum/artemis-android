package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.content.Intent
import android.util.Log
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

private const val TAG = "ConversationShortcuts"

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
        "${shortcutIdPrefix(accountScope)}$courseId-$conversationId"

    private fun shortcutIdPrefix(accountScope: String): String = "conversation-$accountScope-"

    /**
     * Publishes the shortcut of the conversation of the communication, also for a thread, which belongs to its
     * conversation.
     * @param conversation the stored communication of the conversation of a thread, null if there is none.
     * @return the id of the shortcut, null if the system did not publish it.
     */
    fun publish(
        communication: PushCommunicationEntity,
        participants: ConversationParticipants,
        accountScope: String,
        conversation: PushCommunicationEntity? = null
    ): String? {
        val target = communication.target
        val id = shortcutId(accountScope, target.courseId, target.conversationId)
        val deeplink = CommunicationDeeplinks.ToCourseCommunication.inAppLink(target.courseId, target.conversationId)
        val intent = Intent(Intent.ACTION_VIEW, deeplink.toUri())
            // Explicit, so that no other app can receive the tap on the shortcut.
            .setClassName(context, NotificationTargetManager.MAIN_ACTIVITY_CLASS_NAME)

        val labels = labelsOf(id, communication, participants, conversation)
        val builder = ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(labels.short)
        labels.long?.let { long -> builder.setLongLabel(long) }

        val shortcut = builder
            .setIntent(intent)
            .setIcon(participants.icon)
            .setPersons(participants.people.toTypedArray())
            .setLongLived(true)
            .setLocusId(LocusIdCompat(id))
            .build()
        if (!publisher.push(shortcut)) {
            Log.w(TAG, "The system did not publish the conversation shortcut")
            return null
        }
        return id
    }

    private class Labels(
        val short: CharSequence,
        val long: CharSequence?
    )

    /**
     * The push of a reply carries no conversation type, so a thread takes the labels from its conversation: from the
     * stored conversation, else from the shortcut published for it before. Otherwise a reply in a direct message would
     * rename its shortcut to the course.
     */
    private fun labelsOf(
        id: String,
        communication: PushCommunicationEntity,
        participants: ConversationParticipants,
        conversation: PushCommunicationEntity?
    ): Labels {
        if (communication.kind != PushCommunicationKind.THREAD) return labelsOf(communication, participants)
        if (conversation != null) return labelsOf(conversation, participants)
        val existing = publisher.find(id)
        if (existing != null) return Labels(existing.shortLabel, existing.longLabel)
        return labelsOf(communication, participants)
    }

    private fun labelsOf(communication: PushCommunicationEntity, participants: ConversationParticipants): Labels {
        val otherPersonName = if (communication.conversationType == CommunicationNotificationConversationType.ONE_TO_ONE_CHAT) {
            otherPersonName(communication, participants)
        } else {
            null
        }
        if (otherPersonName != null) {
            // The system lists conversations by their label, the title of a direct message would only name the course.
            return Labels(
                short = otherPersonName,
                long = context.getString(R.string.conversation_shortcut_long_label_one_to_one, otherPersonName, communication.courseTitle)
            )
        }
        // A thread would title the shortcut as a reply, the shortcut stands for the whole conversation.
        val conversation = communication.copy(kind = PushCommunicationKind.CONVERSATION)
        return Labels(short = CommunicationNotificationText.conversationTitle(context, conversation), long = null)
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

    /**
     * Removes the shortcuts of all conversations of the account, the shortcuts of other accounts stay.
     */
    fun removeAccount(accountScope: String) {
        publisher.removeWithPrefix(shortcutIdPrefix(accountScope))
    }
}
