package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.content.Intent
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind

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
    private const val EXTRA_GENERAL_TOKEN = "push_communication_tap_general_token"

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
        data class General(val courseId: Long, val notificationId: Int, val token: String?) : Tap
    }

    internal fun putCommunication(intent: Intent, key: PushCommunicationKey, notificationId: Int) {
        intent
            .putExtra(EXTRA_KIND, key.kind.name)
            .putExtra(EXTRA_ID, key.id)
            .putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            // Extras are not part of the identity of a PendingIntent, two notifications can open the same link.
            .setIdentifier("tap:${key.kind.name}:${key.id}:$notificationId")
    }

    internal fun putCourse(intent: Intent, courseId: Long) {
        intent
            .putExtra(EXTRA_COURSE_ID, courseId)
            .setIdentifier("tap:course:$courseId")
    }

    /**
     * @param action keeps the intents of the notification apart, e.g. the tap and the action that opens the course.
     */
    internal fun putGeneral(intent: Intent, courseId: Long, notificationId: Int, token: String, action: String) {
        intent
            .putExtra(EXTRA_COURSE_ID, courseId)
            .putExtra(EXTRA_GENERAL_NOTIFICATION_ID, notificationId)
            .putExtra(EXTRA_GENERAL_TOKEN, token)
            .setIdentifier("tap:general:$action:$notificationId")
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
        val generalToken = intent.getStringExtra(EXTRA_GENERAL_TOKEN)
        intent.removeExtra(EXTRA_KIND)
        intent.removeExtra(EXTRA_ID)
        intent.removeExtra(EXTRA_NOTIFICATION_ID)
        intent.removeExtra(EXTRA_COURSE_ID)
        intent.removeExtra(EXTRA_GENERAL_NOTIFICATION_ID)
        intent.removeExtra(EXTRA_GENERAL_TOKEN)

        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return null

        val kind = PushCommunicationKind.entries.firstOrNull { it.name == kindName }
        return when {
            kind != null -> Tap.Communication(PushCommunicationKey(kind, id), notificationId)
            courseId > 0L && generalNotificationId != 0 -> Tap.General(courseId, generalNotificationId, generalToken)
            courseId > 0L -> Tap.Course(courseId)
            else -> null
        }
    }
}
