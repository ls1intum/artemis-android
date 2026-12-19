package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ChannelManagementNotificationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType

/**
 * What a communication notification shows. The kind decides how notifications are grouped, where they navigate to,
 * which actions they offer and how they are titled.
 */
enum class PushCommunicationKind {
    /** The top-level messages of one conversation, [PushCommunicationKey.id] is the conversation id. */
    CONVERSATION,

    /** The replies in the thread of one post, [PushCommunicationKey.id] is the id of the thread's root post. */
    THREAD,

    /** One event of being added to or removed from a conversation, or of a deleted channel. */
    CHANNEL_MANAGEMENT
}

/**
 * Identifies the stored notification that a push notification belongs to. The id alone is not unique, for example
 * conversation 51 and the thread of post 51 are different notifications.
 */
data class PushCommunicationKey(
    val kind: PushCommunicationKind,
    val id: Long
) {

    /**
     * The id that tells the messages of a communication apart: the post in a conversation, the reply in a thread.
     */
    fun messageIdOf(courseNotificationDTO: CourseNotificationDTO): Long? {
        val parameters = courseNotificationDTO.parameters
        return when (kind) {
            PushCommunicationKind.CONVERSATION -> parameters.postId
            PushCommunicationKind.THREAD -> parameters.replyId?.takeIf { it > 0L }
            PushCommunicationKind.CHANNEL_MANAGEMENT -> null
        }
    }

    companion object {

        /**
         * @return the key, or null if the notification lacks the id that it would be grouped by.
         */
        fun from(courseNotificationDTO: CourseNotificationDTO): PushCommunicationKey? {
            val kind = kindOf(courseNotificationDTO) ?: return null
            val parameters = courseNotificationDTO.parameters
            val id = when (kind) {
                PushCommunicationKind.CONVERSATION -> parameters.channelId
                PushCommunicationKind.THREAD -> parameters.postId
                PushCommunicationKind.CHANNEL_MANAGEMENT -> ChannelManagementNotificationKey.from(courseNotificationDTO)
            }

            return when {
                id == null -> null
                kind != PushCommunicationKind.CHANNEL_MANAGEMENT && id <= 0L -> null
                else -> PushCommunicationKey(kind, id)
            }
        }

        /**
         * A mention is part of a reply only if the server sends the id of that reply. A mention in a top-level
         * message is shown like any other top-level message of the conversation.
         */
        fun kindOf(courseNotificationDTO: CourseNotificationDTO): PushCommunicationKind? {
            return when (courseNotificationDTO.notificationType) {
                StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION -> PushCommunicationKind.CONVERSATION

                StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION,
                StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
                StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION -> PushCommunicationKind.CHANNEL_MANAGEMENT

                ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION -> PushCommunicationKind.THREAD

                ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION ->
                    if ((courseNotificationDTO.parameters.replyId ?: 0L) > 0L) {
                        PushCommunicationKind.THREAD
                    } else {
                        PushCommunicationKind.CONVERSATION
                    }

                else -> null
            }
        }
    }
}
