package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model

/**
 * Notifications about being added to or removed from a conversation, or about a deleted channel,
 * have no post. Each of these events is shown as its own notification, keyed by the server's notification id.
 * The keys are negative, so they cannot collide with post ids, and below -1 and 0, which older app versions used
 * as shared keys for all of these notifications.
 */
internal object ChannelManagementNotificationKey {

    private const val OFFSET = 10L

    fun isChannelManagement(type: NotificationType): Boolean = type in channelManagementTypes

    /**
     * @return the key for the notification, or null if the server sent no usable notification id.
     */
    fun from(courseNotificationDTO: CourseNotificationDTO): Long? {
        val notificationId = courseNotificationDTO.notificationId
        if (notificationId <= 0L || notificationId > Long.MAX_VALUE - OFFSET) return null
        return -(OFFSET + notificationId)
    }

    val legacySharedKeys = listOf(-1L, 0L)

    private val channelManagementTypes = setOf(
        StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION,
        StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
        StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION
    )
}
