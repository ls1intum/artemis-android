package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.GeneralNotificationTapToken
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession

/**
 * Tapping a notification sends no delete intent. The content intents of communication notifications therefore name
 * the tapped notification, so that the app can remove what the system removed from the tray.
 */
object CommunicationNotificationTap {

    private const val EXTRA_KIND = "push_communication_tap_kind"
    private const val EXTRA_ID = "push_communication_tap_id"
    private const val EXTRA_NOTIFICATION_ID = "push_communication_tap_notification_id"
    private const val EXTRA_COURSE_ID = "push_communication_tap_course_id"
    private const val EXTRA_GENERAL_NOTIFICATION_ID = "push_communication_tap_general_notification_id"
    private const val EXTRA_GENERAL_TAP_TOKEN = "push_communication_tap_general_token"

    sealed interface Tap {
        /** A notification of a conversation, thread or channel event was tapped. */
        data class Communication(
            val key: PushCommunicationKey,
            val notificationId: Int
        ) : Tap

        /** The summary of the notifications of a course was tapped, the system removed all of them. */
        data class Course(val courseId: Long) : Tap

        /**
         * A general notification in the group of a course was tapped, or its action that opens the course. An action
         * does not remove its notification, the app removes it.
         */
        data class General(val courseId: Long, val notificationId: Int, val tapToken: String?) : Tap
    }

    internal fun putCommunication(intent: Intent, token: SessionToken, key: PushCommunicationKey, notificationId: Int) {
        NotificationSession.put(intent, token)
            .putExtra(EXTRA_KIND, key.kind.name)
            .putExtra(EXTRA_ID, key.id)
            .putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            // Extras are not part of the identity of a PendingIntent, two notifications can open the same link, and
            // the notifications of two sessions must never share an intent.
            .setIdentifier("tap:${key.kind.name}:${key.id}:$notificationId:${NotificationSession.identity(token)}")
    }

    internal fun putCourse(intent: Intent, token: SessionToken, courseId: Long) {
        NotificationSession.put(intent, token)
            .putExtra(EXTRA_COURSE_ID, courseId)
            .setIdentifier("tap:course:$courseId:${NotificationSession.identity(token)}")
    }

    /**
     * Handles an intent that opened the app. For a tapped notification of the current session, removes what the
     * system removed from the tray. A notification of an ended session, or of an older app version, is only cancelled
     * and the link is removed from the intent, so that the app opens without navigating to a target of another
     * session. The gate must have finished its startup recovery.
     * @return false if the intent belongs to such a stale notification.
     */
    fun handle(
        context: Context,
        intent: Intent,
        sessionGate: SessionGate,
        communicationNotificationManager: CommunicationNotificationManager
    ): Boolean {
        val isFromNotification = NotificationSession.isFromNotification(intent)
        val token = NotificationSession.read(intent)
        val tap = consume(intent)
        if (!isFromNotification && tap == null) return true

        if (token != null && sessionGate.isCurrent(token)) {
            tap?.let { communicationNotificationManager.onNotificationTapped(token, it) }
            return true
        }

        val staleNotificationId = when (tap) {
            is Tap.Communication -> tap.notificationId
            // The action that opens the course does not remove its notification.
            is Tap.General -> tap.notificationId.takeIf {
                GeneralNotificationTapToken.isValid(context, tap.courseId, tap.notificationId, tap.tapToken)
            }

            is Tap.Course, null -> null
        }
        staleNotificationId?.let { NotificationManagerCompat.from(context).cancel(it) }
        intent.data = null
        return false
    }

    /**
     * @param tapToken see [GeneralNotificationTapToken].
     * @param action keeps the intents of the notification apart, e.g. the tap and the action that opens the course.
     */
    internal fun putGeneral(
        intent: Intent,
        token: SessionToken,
        courseId: Long,
        notificationId: Int,
        tapToken: String,
        action: String
    ) {
        NotificationSession.put(intent, token)
            .putExtra(EXTRA_COURSE_ID, courseId)
            .putExtra(EXTRA_GENERAL_NOTIFICATION_ID, notificationId)
            .putExtra(EXTRA_GENERAL_TAP_TOKEN, tapToken)
            .setIdentifier("tap:general:$action:$notificationId:${NotificationSession.identity(token)}")
    }

    /**
     * Reads the tapped notification from the intent and removes it from the intent, so that it is handled only once.
     * An intent relaunched from the recent apps does not report the tap again.
     */
    fun consume(intent: Intent?): Tap? {
        if (intent == null) return null
        val kindName = intent.getStringExtra(EXTRA_KIND)
        val id = intent.getLongExtra(EXTRA_ID, 0)
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val courseId = intent.getLongExtra(EXTRA_COURSE_ID, 0)
        val generalNotificationId = intent.getIntExtra(EXTRA_GENERAL_NOTIFICATION_ID, 0)
        val generalTapToken = intent.getStringExtra(EXTRA_GENERAL_TAP_TOKEN)
        intent.removeExtra(EXTRA_KIND)
        intent.removeExtra(EXTRA_ID)
        intent.removeExtra(EXTRA_NOTIFICATION_ID)
        intent.removeExtra(EXTRA_COURSE_ID)
        intent.removeExtra(EXTRA_GENERAL_NOTIFICATION_ID)
        intent.removeExtra(EXTRA_GENERAL_TAP_TOKEN)

        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null

        val kind = PushCommunicationKind.entries.firstOrNull { it.name == kindName }
        return when {
            kind != null -> Tap.Communication(PushCommunicationKey(kind, id), notificationId)
            courseId > 0L && generalNotificationId != 0 -> Tap.General(courseId, generalNotificationId, generalTapToken)
            courseId > 0L -> Tap.Course(courseId)
            else -> null
        }
    }
}
