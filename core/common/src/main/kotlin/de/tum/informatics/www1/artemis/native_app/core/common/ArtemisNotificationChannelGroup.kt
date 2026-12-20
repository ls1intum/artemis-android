package de.tum.informatics.www1.artemis.native_app.core.common

/**
 * Groups the notification channels in the notification settings of the system, so that the communication channels are
 * listed apart from the updates of courses.
 */
enum class ArtemisNotificationChannelGroup(
    val id: String,
    val title: Int
) {
    Communication(
        "communication-notification-channel-group",
        R.string.push_notification_channel_group_communication_name
    ),
    CourseUpdates(
        "course-updates-notification-channel-group",
        R.string.push_notification_channel_group_course_updates_name
    )
}
