package de.tum.informatics.www1.artemis.native_app.core.common

import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat

object ArtemisNotificationChannels {

    private val inheritingChannels = listOf(
        ArtemisNotificationChannel.AnnouncementNotificationChannel,
        ArtemisNotificationChannel.DirectMessageNotificationChannel,
        ArtemisNotificationChannel.MentionNotificationChannel
    )

    /**
     * Creates all notification channels. Channels that are new in this version start with the
     * importance the user already chose for the communication channel (capped at high), so a
     * user who muted or lowered the old channel does not suddenly get loud notifications.
     */
    fun createAll(context: Context) {
        val notificationManager = NotificationManagerCompat.from(context)

        // The groups exist before their channels. An existing channel without group gets its group once, the system
        // keeps the settings of the user for it.
        ArtemisNotificationChannelGroup.entries.forEach { group ->
            notificationManager.createNotificationChannelGroup(
                NotificationChannelGroup(group.id, context.getString(group.title))
            )
        }

        val inheritedImportance = notificationManager
            .getNotificationChannel(ArtemisNotificationChannel.CommunicationNotificationChannel.id)
            ?.importance
            ?.coerceAtMost(NotificationManager.IMPORTANCE_HIGH)

        ArtemisNotificationChannel.entries.forEach { artemisChannel ->
            val isNewInheritingChannel = artemisChannel in inheritingChannels &&
                    notificationManager.getNotificationChannel(artemisChannel.id) == null

            val importance = if (isNewInheritingChannel) {
                inheritedImportance ?: artemisChannel.importance
            } else {
                artemisChannel.importance
            }

            val channel = NotificationChannel(
                artemisChannel.id,
                context.getString(artemisChannel.title),
                importance
            )
            channel.description = context.getString(artemisChannel.description)
            channel.group = artemisChannel.group.id

            notificationManager.createNotificationChannel(channel)
        }
    }
}
