package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteCourseNotificationsReceiver

/**
 * The communication notifications of a course form one group with its own summary. Without it, Android groups the
 * notifications itself with a summary that only opens the app.
 */
internal object CommunicationNotificationSummary {

    private const val TAG = "CommunicationNotificationSummary"

    /** The tag keeps the id of the summary apart from the ids of all other notifications. */
    private const val SUMMARY_ID = 0

    fun groupKey(courseId: Long): String = "communication_course_$courseId"

    private fun summaryTag(courseId: Long): String = "communication_course_summary_$courseId"

    /**
     * Posts or updates the summary of the course for the session of [token]. Tapping it opens the communication of the
     * course.
     */
    fun show(context: Context, token: SessionToken, courseId: Long, courseTitle: String) {
        val notification = NotificationCompat.Builder(context, ArtemisNotificationChannel.CommunicationNotificationChannel.id)
            .setSmallIcon(R.drawable.push_notification_icon)
            .setContentTitle(courseTitle)
            .setGroup(groupKey(courseId))
            .setGroupSummary(true)
            // Only the notifications of the group alert, posting or updating the summary never does.
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            // The system removes an auto cancel summary together with the last notification of the group that is tapped.
            .setAutoCancel(true)
            .setContentIntent(NotificationTargetManager.getCourseCommunicationContentIntent(context, token, courseId))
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
