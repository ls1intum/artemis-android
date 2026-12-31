package de.tum.informatics.www1.artemis.native_app.core.common

import android.app.NotificationManager

enum class ArtemisNotificationChannel(
    val id: String,
    val title: Int,
    val description: Int,
    val importance: Int = NotificationManager.IMPORTANCE_DEFAULT,
    val group: ArtemisNotificationChannelGroup = ArtemisNotificationChannelGroup.Communication
) {
    MiscNotificationChannel(
        "misc-notification-channel",
        R.string.push_notification_channel_misc_name,
        R.string.push_notification_channel_misc_description,
        NotificationManager.IMPORTANCE_DEFAULT,
        ArtemisNotificationChannelGroup.CourseUpdates
    ),
    AnnouncementNotificationChannel(
        "announcement-notification-channel",
        R.string.push_notification_channel_announcement_name,
        R.string.push_notification_channel_announcement_description,
        NotificationManager.IMPORTANCE_HIGH
    ),
    DirectMessageNotificationChannel(
        "direct-message-notification-channel",
        R.string.push_notification_channel_direct_message_name,
        R.string.push_notification_channel_direct_message_description,
        NotificationManager.IMPORTANCE_HIGH
    ),
    MentionNotificationChannel(
        "mention-notification-channel",
        R.string.push_notification_channel_mention_name,
        R.string.push_notification_channel_mention_description,
        NotificationManager.IMPORTANCE_HIGH
    ),
    CommunicationNotificationChannel(
        "communication-notification-channel",
        R.string.push_notification_channel_communication_name,
        R.string.push_notification_channel_communication_description,
        NotificationManager.IMPORTANCE_HIGH
    )
}