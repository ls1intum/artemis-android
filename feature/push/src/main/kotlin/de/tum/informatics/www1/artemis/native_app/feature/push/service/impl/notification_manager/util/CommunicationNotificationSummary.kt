package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.app.Notification
import android.content.Context
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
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

    private const val SUMMARY_TAG_PREFIX = "communication_course_summary_"

    /** As many lines as the system shows for an inbox style. */
    private const val MAX_LINES = 5

    fun groupKey(courseId: Long): String = "communication_course_$courseId"

    private fun summaryTag(courseId: Long): String = "$SUMMARY_TAG_PREFIX$courseId"

    /**
     * Posting into a group and cancelling its summary because the group looks empty must not interleave: the system
     * cancels the notifications of a group together with its summary, also one posted right before. Communication and
     * general notifications are posted by different managers, so both hold this lock for it.
     */
    inline fun <T> withGroupLock(block: () -> T): T = synchronized(this) { block() }

    /**
     * The courses whose summary is shown, also courses with only general notifications, which are not stored.
     */
    fun shownCourseIds(shown: List<StatusBarNotification>): Set<Long> = shown
        .mapNotNull { notification -> notification.tag?.takeIf { tag -> tag.startsWith(SUMMARY_TAG_PREFIX) } }
        .mapNotNull { tag -> tag.removePrefix(SUMMARY_TAG_PREFIX).toLongOrNull() }
        .toSet()

    /**
     * Brings the summary of the course in line with the notifications of its group: cancelled when none is left, else
     * posted or updated with a line per notification. Takes the group lock, call it in the same lock as the post or
     * cancel it follows. The system reports a post or cancel only a little later, so [posted] and [cancelledIds] name
     * what just changed.
     * @param courseTitle the title of the course, null to keep the one of the shown summary.
     */
    fun reconcile(
        context: Context,
        courseId: Long,
        activeNotifications: ActiveNotificationsProvider,
        courseTitle: String? = null,
        posted: Pair<Int, Notification>? = null,
        cancelledIds: Set<Int> = emptySet()
    ) = withGroupLock {
        if (courseId <= 0L) return@withGroupLock
        val groupKey = groupKey(courseId)
        val shown = activeNotifications.activeNotifications()
        val children = shown
            .filter { notification ->
                notification.tag == null &&
                        notification.id !in cancelledIds &&
                        notification.id != posted?.first &&
                        notification.notification.group == groupKey &&
                        notification.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
            }
            .map { notification -> notification.notification } + listOfNotNull(posted?.second)
        if (children.isEmpty()) {
            cancel(context, courseId)
            return@withGroupLock
        }
        val title = courseTitle ?: shown
            .firstOrNull { notification -> notification.tag == summaryTag(courseId) }
            ?.notification?.extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            // Without a title there is nothing to name the group with, the system then groups it itself.
            ?: return@withGroupLock
        show(context, courseId, title, children)
    }

    /**
     * Removes a notification that is not stored, a general notification, from the group of its course.
     */
    fun removeChild(context: Context, courseId: Long, notificationId: Int, activeNotifications: ActiveNotificationsProvider) =
        withGroupLock {
            NotificationManagerCompat.from(context).cancel(notificationId)
            reconcile(context, courseId, activeNotifications, cancelledIds = setOf(notificationId))
        }

    /**
     * Posts or updates the summary of the course. Tapping it opens the communication of the course.
     */
    private fun show(context: Context, courseId: Long, courseTitle: String, children: List<Notification>) {
        // Shown where the group cannot be expanded, e.g. on a watch: the newest notifications first.
        val lines = children
            .sortedByDescending { notification -> notification.`when` }
            .take(MAX_LINES)
            .mapNotNull(::summaryLine)
        val style = NotificationCompat.InboxStyle()
            .setSummaryText(courseTitle)
            .also { inbox -> lines.forEach(inbox::addLine) }
        val count = context.resources.getQuantityString(R.plurals.push_notification_summary_count, children.size, children.size)
        val notification = NotificationCompat.Builder(context, ArtemisNotificationChannel.CommunicationNotificationChannel.id)
            .setSmallIcon(R.drawable.push_notification_icon)
            .setContentTitle(courseTitle)
            .setContentText(count)
            .setStyle(style)
            // The header of the group shows the sub text, so that the course is named above its notifications.
            .setSubText(courseTitle)
            .setGroup(groupKey(courseId))
            .setGroupSummary(true)
            // Only the notifications of the group alert, posting or updating the summary never does.
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            // The system removes an auto cancel summary together with the last notification of the group that is tapped.
            .setAutoCancel(true)
            .setContentIntent(NotificationTargetManager.getCourseCommunicationContentIntent(context, courseId))
            // A lock screen that hides sensitive content names neither the course nor the messages, only how many.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, ArtemisNotificationChannel.CommunicationNotificationChannel.id)
                    .setSmallIcon(R.drawable.push_notification_icon)
                    .setContentTitle(context.getString(R.string.public_title_general))
                    .setContentText(count)
                    .build()
            )
            .setDeleteIntent(DeleteCourseNotificationsReceiver.buildPendingIntent(context, courseId))
            .build()

        try {
            NotificationManagerCompat.from(context).notify(summaryTag(courseId), SUMMARY_ID, notification)
        } catch (e: SecurityException) {
            Log.e(TAG, "Could not post the summary due to missing permission.")
        }
    }

    /**
     * "<title>: <text>", the title in bold. A conversation is named by its title, a direct message by its sender, the
     * text of a message in a conversation with several persons starts with its sender.
     */
    private fun summaryLine(notification: Notification): CharSequence? {
        val messaging = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        val (title, text) = if (messaging != null) {
            val message = messaging.messages.lastOrNull() ?: return null
            val sender = message.person?.name
            val conversationTitle = messaging.conversationTitle
            if (conversationTitle != null) {
                conversationTitle to (if (sender != null) "$sender: ${message.text}" else message.text)
            } else {
                (sender ?: messaging.user.name) to message.text
            }
        } else {
            notification.extras.getCharSequence(Notification.EXTRA_TITLE) to
                    notification.extras.getCharSequence(Notification.EXTRA_TEXT)
        }
        if (title.isNullOrBlank()) return text?.takeIf { it.isNotBlank() }
        return buildSpannedString {
            bold { append(title) }
            if (!text.isNullOrBlank()) append(": ").append(text)
        }
    }

    fun cancel(context: Context, courseId: Long) {
        NotificationManagerCompat.from(context).cancel(summaryTag(courseId), SUMMARY_ID)
    }
}
