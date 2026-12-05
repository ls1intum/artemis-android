package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat

/**
 * The notifications that the app currently shows in the notification tray.
 * The stored communications outlive their notifications, e.g. after a reboot, a force stop or revoked permission, none
 * of which report a delete intent. What is actually shown therefore decides what is still in use.
 */
internal fun interface ActiveNotificationsProvider {

    fun activeNotifications(): List<StatusBarNotification>

    companion object {
        fun system(context: Context) = ActiveNotificationsProvider {
            NotificationManagerCompat.from(context).activeNotifications
        }
    }
}
