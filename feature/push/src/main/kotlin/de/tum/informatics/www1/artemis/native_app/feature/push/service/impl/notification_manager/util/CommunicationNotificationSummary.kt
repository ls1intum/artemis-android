package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.app.Notification
import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteCourseNotificationsReceiver

/**
 * All notifications of a course, its conversations as well as its general notifications, form one group with its own
 * summary, which names the course in the header of the group. Without it, Android groups the notifications itself with a
 * summary that only opens the app.
 */
internal object CommunicationNotificationSummary {

    private const val TAG = "CommunicationNotificationSummary"

    /** The tag keeps the id of the summary apart from the ids of all other notifications. */
    private const val SUMMARY_ID = 0

    /** Guarded by the group lock: the ids of the notifications that [removeChild] removed. */
    private val removedChildren = mutableSetOf<Int>()

    fun groupKey(courseId: Long): String = "communication_course_$courseId"

    private fun summaryTag(courseId: Long): String = "communication_course_summary_$courseId"

    /**
     * Posting into a group and cancelling its summary because the group looks empty must not interleave: the system
     * cancels the notifications of a group together with its summary, also one posted right before. Communication and
     * general notifications are posted by different managers, so both hold this lock for it.
     */
    inline fun <T> withGroupLock(block: () -> T): T = synchronized(this) { block() }

    /**
     * Cancels the summary if no notification of the course is shown anymore, regardless of what is stored: stored
     * communications can outlive their notifications and must not keep a summary without notifications.
     * [cancelledIds] were just cancelled and are ignored, the system may still list them for a moment.
     */
    fun cancelIfEmpty(
        context: Context,
        courseId: Long,
        activeNotifications: ActiveNotificationsProvider,
        cancelledIds: Set<Int> = emptySet()
    ) = withGroupLock {
        if (courseId <= 0L) return@withGroupLock
        val groupKey = groupKey(courseId)
        val hasShownChild = activeNotifications.activeNotifications().any { shown ->
            shown.tag == null &&
                    shown.id !in cancelledIds &&
                    shown.notification.group == groupKey &&
                    shown.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
        }
        if (!hasShownChild) cancel(context, courseId)
    }

    /**
     * Removes a notification that is not stored, a general notification, from the group of its course.
     */
    fun removeChild(context: Context, courseId: Long, notificationId: Int, activeNotifications: ActiveNotificationsProvider) =
        withGroupLock {
            NotificationManagerCompat.from(context).cancel(notificationId)
            removedChildren += notificationId
            cancelIfEmpty(context, courseId, activeNotifications, cancelledIds = setOf(notificationId))
        }

    /**
     * Whether the notification was removed with [removeChild], also while the system still lists it.
     */
    fun isRemoved(notificationId: Int): Boolean = withGroupLock { notificationId in removedChildren }

    /**
     * To be called before the first post of a notification, whose id may have been used before.
     */
    fun forgetRemoval(notificationId: Int) = withGroupLock { removedChildren -= notificationId }

    /**
     * Posts or updates the summary of the course for the session of [token]. Tapping it opens the communication of the
     * course.
     */
    fun show(context: Context, token: SessionToken, courseId: Long, courseTitle: String) {
        val notification = NotificationCompat.Builder(context, ArtemisNotificationChannel.CommunicationNotificationChannel.id)
            .setSmallIcon(R.drawable.push_notification_icon)
            .setContentTitle(courseTitle)
            // The header of the group shows the sub text, so that the course is named above its notifications.
            .setSubText(courseTitle)
            .setGroup(groupKey(courseId))
            .setGroupSummary(true)
            // Only the notifications of the group alert, posting or updating the summary never does.
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            // The system removes an auto cancel summary together with the last notification of the group that is tapped.
            .setAutoCancel(true)
            .setContentIntent(NotificationTargetManager.getCourseCommunicationContentIntent(context, token, courseId))
            // A lock screen that hides sensitive content does not name the course.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, ArtemisNotificationChannel.CommunicationNotificationChannel.id)
                    .setSmallIcon(R.drawable.push_notification_icon)
                    .setContentTitle(context.getString(R.string.public_title_general))
                    .build()
            )
            .setDeleteIntent(DeleteCourseNotificationsReceiver.buildPendingIntent(context, token, courseId))
            .build()

        try {
            NotificationManagerCompat.from(context).notify(summaryTag(courseId), SUMMARY_ID, notification)
        } catch (e: SecurityException) {
            Log.e(TAG, "Could not post the summary due to missing permission.")
        }
    }

    fun cancel(context: Context, courseId: Long) {
        NotificationManagerCompat.from(context).cancel(summaryTag(courseId), SUMMARY_ID)
    }
}
