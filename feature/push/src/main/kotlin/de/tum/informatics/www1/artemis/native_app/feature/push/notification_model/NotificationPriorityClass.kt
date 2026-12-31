package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model

import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType

/**
 * The priority class of a notification. Declared in rank order, so the ordinal is the rank minus one.
 */
enum class NotificationPriorityClass {
    ANNOUNCEMENT,
    DIRECT_MESSAGE,
    MENTION,
    CHAT,
    OTHER
}

val NotificationPriorityClass.isConversation: Boolean
    get() = when (this) {
        NotificationPriorityClass.ANNOUNCEMENT,
        NotificationPriorityClass.DIRECT_MESSAGE,
        NotificationPriorityClass.MENTION,
        NotificationPriorityClass.CHAT -> true

        NotificationPriorityClass.OTHER -> false
    }

/**
 * Orders the notifications of the group of a course by their rank, the announcement first. The system compares sort keys
 * as strings, the single digit ordinals keep that order.
 */
val NotificationPriorityClass.sortKey: String
    get() = ordinal.toString()

fun NotificationType.priorityClass(
    conversationType: CommunicationNotificationConversationType?
): NotificationPriorityClass = when (this) {
    is StandalonePostCommunicationNotificationType -> when (this) {
        StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION ->
            NotificationPriorityClass.ANNOUNCEMENT

        StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION ->
            when (conversationType) {
                CommunicationNotificationConversationType.ONE_TO_ONE_CHAT,
                CommunicationNotificationConversationType.GROUP_CHAT -> NotificationPriorityClass.DIRECT_MESSAGE

                CommunicationNotificationConversationType.CHANNEL,
                null -> NotificationPriorityClass.CHAT
            }

        StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION,
        StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
        StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION ->
            NotificationPriorityClass.OTHER
    }

    is ReplyPostCommunicationNotificationType -> when (this) {
        ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION -> NotificationPriorityClass.MENTION
        ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION -> NotificationPriorityClass.CHAT
    }

    is GeneralNotificationType -> NotificationPriorityClass.OTHER
    UnknownNotificationType -> NotificationPriorityClass.OTHER
}
