package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.os.SystemClock
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import kotlin.time.Instant

/**
 * The stored communications and their notifications belong to a session. Methods that take a [SessionToken] only store
 * and post in gated commits of that session, what takes long, e.g. loading images, happens outside of the gate. The
 * methods that only delete do not check the session themselves: call them inside SessionGate.commitIfCurrent of the
 * session the notification belongs to.
 */
interface CommunicationNotificationManager {
    suspend fun popNotification(
        token: SessionToken,
        artemisNotification: ArtemisNotification<CommunicationNotificationType>
    )

    /**
     * @return true if the communication is stored and still shown as the notification with [notificationId].
     */
    suspend fun hasCommunication(key: PushCommunicationKey, notificationId: Int): Boolean

    /**
     * Add a message to the notification sent by the user themself using direct reply.
     * Nothing happens if the notification with [notificationId] was cleared in the meantime.
     */
    suspend fun addSelfMessage(
        token: SessionToken,
        key: PushCommunicationKey,
        notificationId: Int,
        authorId: String,
        authorName: String,
        authorImageUrl: String?,
        body: String,
        date: Instant
    )

    /**
     * Reads the notification from the database and pops the notification
     */
    suspend fun repopNotification(token: SessionToken, key: PushCommunicationKey)

    /**
     * Deletes a communication and clears the notification from the notification tray.
     * If [notificationId] is given, the communication is only deleted if it is still shown as this notification.
     */
    suspend fun deleteCommunication(key: PushCommunicationKey, notificationId: Int? = null)

    /**
     * Deletes all communications of a conversation, its messages and threads, and clears their notifications.
     */
    suspend fun deleteConversationCommunications(courseId: Long, conversationId: Long)

    /**
     * Deletes all communications of the conversation that the notification of [key] belongs to, like
     * [deleteConversationCommunications], if it is still shown as the notification with [notificationId].
     * @return false if the notification was cleared or replaced in the meantime, then nothing is deleted.
     */
    suspend fun deleteConversationCommunicationsOf(key: PushCommunicationKey, notificationId: Int): Boolean

    /**
     * Deletes the communications of a course whose notifications are no longer shown, e.g. after their summary was
     * dismissed or tapped, which makes the system remove all of them. A communication that is shown again, e.g. because
     * a message arrived in the meantime, is kept. Cancels the summary if no notification of the course is shown.
     * @param removedAt the elapsed time at which the app learned of the removal, a later post is kept.
     */
    suspend fun deleteCourseCommunications(courseId: Long, removedAt: Long = SystemClock.elapsedRealtime())

    /**
     * Removes what the system removed from the tray when a notification of the session of [token] was tapped, only
     * while that session is current. Returns immediately, the work is not bound to the caller, e.g. an activity that
     * is destroyed in the meantime.
     */
    fun onNotificationTapped(token: SessionToken, tap: CommunicationNotificationTap.Tap)
}
