package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPriorityClass

/**
 * The notification channel a notification of this priority class is posted in.
 */
val NotificationPriorityClass.notificationChannel: ArtemisNotificationChannel
    get() = when (this) {
        NotificationPriorityClass.ANNOUNCEMENT -> ArtemisNotificationChannel.AnnouncementNotificationChannel
        NotificationPriorityClass.DIRECT_MESSAGE -> ArtemisNotificationChannel.DirectMessageNotificationChannel
        NotificationPriorityClass.MENTION -> ArtemisNotificationChannel.MentionNotificationChannel
        NotificationPriorityClass.CHAT -> ArtemisNotificationChannel.CommunicationNotificationChannel
        NotificationPriorityClass.OTHER -> ArtemisNotificationChannel.MiscNotificationChannel
    }

/**
 * The priority class whose notifications are posted in the channel with this id, null for any other channel.
 */
fun priorityClassOfChannel(channelId: String?): NotificationPriorityClass? =
    NotificationPriorityClass.entries.firstOrNull { priorityClass -> priorityClass.notificationChannel.id == channelId }
