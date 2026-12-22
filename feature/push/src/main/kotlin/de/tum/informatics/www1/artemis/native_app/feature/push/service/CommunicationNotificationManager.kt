package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.os.SystemClock
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import kotlin.time.Instant

interface CommunicationNotificationManager {
    /**
     * Stores the communication of the push and shows its notification. The push is dropped after a logout, or when
     * nothing is persisted and nobody is signed in, or when the account changed since the push was received. A
     * signed-in account other than the persisted one is adopted first, which removes everything of the persisted one.
     * @param receivedScope the [receptionScope] when the push was received.
     */
    suspend fun popNotification(
        artemisNotification: ArtemisNotification<CommunicationNotificationType>,
        receivedScope: String?
    )

    /**
     * Posts a notification that is not stored, e.g. a general notification, only for the account that the push was
     * received for. It runs serialised with the cleanup of an account, so that such a notification never appears after a
     * logout or for another account. [post] must not suspend.
     * @param receivedScope the [receptionScope] when the push was received.
     * @return false if the push was dropped and [post] did not run.
     */
    suspend fun postUnderAdmittedScope(receivedScope: String?, post: () -> Unit): Boolean

    /**
     * The account that a push received now belongs to, taken before the push is processed, which can take a while.
     * @return null if a push received now is dropped.
     */
    suspend fun receptionScope(): String?

    /**
     * @return true if the communication is stored and still shown as the notification with [notificationId].
     */
    suspend fun hasCommunication(key: PushCommunicationKey, notificationId: Int): Boolean

    /**
     * Add a message to the notification sent by the user themself using direct reply.
     * Nothing happens if the notification with [notificationId] was cleared in the meantime.
     */
    suspend fun addSelfMessage(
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
    suspend fun repopNotification(key: PushCommunicationKey)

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
     * Removes what the system removed from the tray when a notification was tapped. Returns immediately, the work is
     * not bound to the caller, e.g. an activity that is destroyed in the meantime.
     */
    fun onNotificationTapped(tap: CommunicationNotificationTap.Tap)

    /**
     * Removes the communications, notifications and shortcuts of the signed-in account before it logs out. Pushes of
     * this login session are dropped from now on, also while it is still signed in for a moment.
     */
    suspend fun clearForLogout()

    /**
     * Removes the communications, notifications and shortcuts of another account once a different account or server
     * is signed in. Not being signed in without a logout keeps them, e.g. after the process of a login without
     * "remember me" ended. Reads the current account itself, so that a late call never clears the account that is
     * signed in now.
     */
    suspend fun reconcileScope()
}
