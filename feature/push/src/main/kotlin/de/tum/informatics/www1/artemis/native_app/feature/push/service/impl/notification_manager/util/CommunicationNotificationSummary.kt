package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.app.Notification
import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.text.bold
import androidx.core.text.buildSpannedString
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

    /** As many lines as the system shows for an inbox style. */
    private const val MAX_LINES = 5

    /**
     * How long a post or cancel is remembered. The system lists a post or cancel only once it has processed it, a bit
     * later than it was made.
     */
    private const val PENDING_MILLIS = 5_000L

    /**
     * Guarded by the group lock: the notifications posted into a group and the ids cancelled in the last
     * [PENDING_MILLIS], with the elapsed time of the post or cancel.
     */
    private val recentPosts = mutableMapOf<Int, Pair<Long, Notification>>()

    private val recentCancels = mutableMapOf<Int, Long>()

    /**
     * Guarded by the group lock: the title of each course whose summary was posted, for a change that names no title
     * while the system does not list the summary yet.
     */
    private val courseTitles = mutableMapOf<Long, String>()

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
     * Brings the summary of the course in line with the notifications of its group: cancelled when none is left, else
     * posted or updated with a line per notification. Takes the group lock, call it in the same lock as the post or
     * cancel it follows. The system reports a post or cancel only a little later, so [posted] and [cancelledIds] name
     * what just changed.
     * They are remembered for a few seconds, so that a later change of the group sees them as well.
     * @param token the session the notifications belong to. Without one the summary is only cancelled, never posted.
     * @param courseTitle the title of the course, null to keep the one of the shown summary.
     * @param groupRemovedAt the elapsed time at which the app learned that the system removed the group, e.g.
     * because its summary was tapped or dismissed: what was posted before is gone with it, what was posted later is kept.
     * A post between the removal and this time is taken for removed too, the system does not tell when it removed it.
     */
    fun reconcile(
        context: Context,
        token: SessionToken?,
        courseId: Long,
        activeNotifications: ActiveNotificationsProvider,
        courseTitle: String? = null,
        posted: Pair<Int, Notification>? = null,
        cancelledIds: Set<Int> = emptySet(),
        groupRemovedAt: Long? = null
    ) = withGroupLock {
        if (courseId <= 0L) return@withGroupLock
        val groupKey = groupKey(courseId)
        val now = SystemClock.elapsedRealtime()
        recentPosts.values.removeAll { (time, _) -> now - time > PENDING_MILLIS }
        recentCancels.values.removeAll { time -> now - time > PENDING_MILLIS }
        if (groupRemovedAt != null) forgetPosts(groupKey, postedUntil = groupRemovedAt)
        cancelledIds.forEach { id ->
            recentPosts.remove(id)
            recentCancels[id] = now
        }
        if (posted != null) {
            recentCancels.remove(posted.first)
            // The system never lists a post that it blocked.
            if (isBlocked(context, posted.second)) {
                recentPosts.remove(posted.first)
            } else {
                recentPosts[posted.first] = now to posted.second
            }
        }

        val shown = activeNotifications.activeNotifications()
        val pending = recentPosts.filterValues { (_, notification) -> notification.group == groupKey }
        val children = shown
            .filter { notification ->
                notification.tag == null &&
                        notification.id !in recentCancels &&
                        notification.id !in pending &&
                        notification.notification.group == groupKey &&
                        notification.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0
            }
            .map { notification -> notification.notification } + pending.values.map { (_, notification) -> notification }
        if (children.isEmpty()) {
            cancel(context, courseId)
            return@withGroupLock
        }
        if (token == null) return@withGroupLock
        val title = courseTitle ?: courseTitles[courseId] ?: shown
            .firstOrNull { notification -> notification.tag == summaryTag(courseId) }
            ?.notification?.extras?.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
            // Without a title there is nothing to name the group with, the system then groups it itself.
            ?: return@withGroupLock
        courseTitles[courseId] = title
        show(context, token, courseId, title, children)
    }

    /**
     * Removes a general notification, which is not stored, and brings the summary of its course in line. Only called
     * for a notification the app named itself, see GeneralNotificationTapToken.
     */
    fun removeChild(
        context: Context,
        token: SessionToken,
        courseId: Long,
        notificationId: Int,
        activeNotifications: ActiveNotificationsProvider
    ) = withGroupLock {
        NotificationManagerCompat.from(context).cancel(notificationId)
        removedChildren += notificationId
        reconcile(context, token, courseId, activeNotifications, cancelledIds = setOf(notificationId))
    }

    /**
     * @return the ids posted into the group of the course after the elapsed time [since], which the system may not
     * list yet.
     */
    fun postedAfter(courseId: Long, since: Long): Set<Int> = withGroupLock {
        val groupKey = groupKey(courseId)
        recentPosts
            .filterValues { (time, notification) -> time > since && notification.group == groupKey }
            .keys
            .toSet()
    }

    /**
     * Forgets everything about the notifications and courses of a session, when it ends and between tests.
     */
    fun forgetAll() = withGroupLock {
        recentPosts.clear()
        recentCancels.clear()
        courseTitles.clear()
        removedChildren.clear()
    }

    /**
     * The system drops a notification without a word if the user turned off the notifications of the app, or the
     * channel, the group of channels or the conversation it is posted to.
     */
    private fun isBlocked(context: Context, notification: Notification): Boolean {
        val notificationManager = NotificationManagerCompat.from(context)
        if (!notificationManager.areNotificationsEnabled()) return true

        val channelId = NotificationCompat.getChannelId(notification) ?: return false
        val shortcutId = NotificationCompat.getShortcutId(notification)
        val channel = if (shortcutId != null) {
            // The channel itself, unless the user changed the settings of the conversation.
            notificationManager.getNotificationChannelCompat(channelId, shortcutId)
        } else {
            notificationManager.getNotificationChannelCompat(channelId)
        } ?: return false
        if (channel.importance == NotificationManagerCompat.IMPORTANCE_NONE) return true
        return channel.group?.let(notificationManager::getNotificationChannelGroupCompat)?.isBlocked == true
    }

    /**
     * @param postedUntil forgets only what was posted until this elapsed time, all if null.
     */
    private fun forgetPosts(groupKey: String, postedUntil: Long? = null) {
        recentPosts.values.removeAll { (time, notification) ->
            notification.group == groupKey && (postedUntil == null || time <= postedUntil)
        }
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
    private fun show(context: Context, token: SessionToken, courseId: Long, courseTitle: String, children: List<Notification>) {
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
            .setContentIntent(NotificationTargetManager.getCourseCommunicationContentIntent(context, token, courseId))
            // A lock screen that hides sensitive content names neither the course nor the messages, only how many.
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(
                NotificationCompat.Builder(context, ArtemisNotificationChannel.CommunicationNotificationChannel.id)
                    .setSmallIcon(R.drawable.push_notification_icon)
                    .setContentTitle(context.getString(R.string.public_title_general))
                    .setContentText(count)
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
                // The title of a direct message, also of a thread in it, names its only other person already.
                conversationTitle to (if (sender != null && messaging.isGroupConversation) "$sender: ${message.text}" else message.text)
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

    /**
     * Cancels the summary, and with it all notifications of its group.
     */
    fun cancel(context: Context, courseId: Long) = withGroupLock {
        forgetPosts(groupKey(courseId))
        NotificationManagerCompat.from(context).cancel(summaryTag(courseId), SUMMARY_ID)
    }
}
