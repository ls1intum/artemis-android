package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import io.ktor.http.Url
import java.security.MessageDigest

private const val TAG = "ConversationShortcuts"

/**
 * Marks the shortcuts of conversations that accept text shared from other apps, see the share target in
 * res/xml/shortcuts.xml of the app.
 */
internal const val SHARE_CONVERSATION_CATEGORY = "de.tum.cit.aet.artemis.SHARE_CONVERSATION"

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
        // The push of a reply carries no conversation type. Without its stored conversation, a thread keeps the shortcut
        // published for its conversation before, which knows its labels and icon. Rebuilt from the reply, a direct
        // message would be renamed to the course and an announcement would lose its megaphone.
        if (communication.kind == PushCommunicationKind.THREAD && conversation == null && publisher.find(id) != null) {
            return id
        }
        val deeplink = CommunicationDeeplinks.ToCourseCommunication.inAppLink(target.courseId, target.conversationId)
        val intent = Intent(Intent.ACTION_VIEW, deeplink.toUri())
            // Explicit, so that no other app can receive the tap on the shortcut.
            .setClassName(context, NotificationTargetManager.MAIN_ACTIVITY_CLASS_NAME)

        val labels = labelsOf(conversation ?: communication, participants)
        val builder = ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(labels.short)
        labels.long?.let { long -> builder.setLongLabel(long) }

        // Shared text becomes a new top-level message, so only conversations that the user can post in are offered. A
        // thread knows that only from its stored conversation.
        val shareSource = if (communication.kind == PushCommunicationKind.THREAD) conversation else communication
        if (shareSource != null && shareSource.kind == PushCommunicationKind.CONVERSATION && shareSource.supportsReply) {
            builder.setCategories(setOf(SHARE_CONVERSATION_CATEGORY))
        }

        val shortcut = builder
            .setIntent(intent)
            .setIcon(ConversationIcon.of(context, conversation ?: communication, participants))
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
     * Both labels are the title of the notification, the system shows either of them, e.g. as the title of the
     * notification of the conversation and in its settings.
     */
    private fun labelsOf(communication: PushCommunicationEntity, participants: ConversationParticipants): Labels {
        // A thread would title the shortcut as a reply, the shortcut stands for the whole conversation.
        val conversation = communication.copy(kind = PushCommunicationKind.CONVERSATION)
        val title = CommunicationNotificationText.conversationTitle(context, conversation, participants)
        return Labels(short = title, long = title)
    }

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
