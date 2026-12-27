package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.util.Log
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationTargetGenerator
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.getNotificationPlaceholders
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager.toJsonString
import kotlin.time.Instant

@Dao
interface PushCommunicationDao {

    companion object {
        private const val TAG = "PushCommunicationDao"
    }

    @Query("select exists(select * from push_communication where kind = :kind and parent_id = :parentId)")
    suspend fun hasPushCommunication(kind: PushCommunicationKind, parentId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPushCommunication(pushCommunicationEntity: PushCommunicationEntity)

    /**
     * A mention in a top-level message carries no conversation type, a later message of the same conversation can.
     */
    @Query(
        """
        update push_communication set course_title = :courseTitle, chat_type = coalesce(chat_type, :conversationTypeString)
        where kind = :kind and parent_id = :parentId
        """
    )
    suspend fun updatePushCommunication(
        kind: PushCommunicationKind,
        parentId: Long,
        courseTitle: String,
        conversationTypeString: String?
    )

    /**
     * A conversation can turn out to be an announcement channel after it was stored, e.g. when a mention arrived first.
     */
    @Query("update push_communication set notification_type = :notificationTypeString where kind = :kind and parent_id = :parentId")
    suspend fun updateNotificationType(kind: PushCommunicationKind, parentId: Long, notificationTypeString: String)

    @Insert
    suspend fun insertCommunicationMessage(communicationMessageEntity: CommunicationMessageEntity)

    /**
     * @return The key of the communication the message was added to,
     * or null if the notification was not stored and must not be shown.
     */
    @Transaction
    suspend fun insertNotification(
        artemisNotification: ArtemisNotification<CommunicationNotificationType>,
        generateNotificationId: suspend () -> Int,
        isPostFromAppUser: suspend (CommunicationNotificationPlaceholderContent) -> Boolean
    ): PushCommunicationKey? {
        val courseNotificationDTO = artemisNotification.courseNotificationDTO
        // Replies without a root post, messages without a conversation and channel events without a notification id
        // cannot be grouped and opened correctly.
        val key = PushCommunicationKey.from(courseNotificationDTO) ?: run {
            Log.w(TAG, "Skipping communication notification without the id it is grouped by")
            return null
        }

        // The same event delivered twice must not add a second message.
        if (key.kind == PushCommunicationKind.CHANNEL_MANAGEMENT && hasPushCommunication(key.kind, key.id)) return null

        val targetString = if (key.kind == PushCommunicationKind.CONVERSATION) {
            // The notification of a conversation opens the conversation, not one of its messages.
            // A post id of -1 stands for the conversation itself, see NotificationTargetManager.getMetisDeeplink.
            NotificationTargetGenerator.generateCommunicationTarget(courseNotificationDTO)
                .copy(postId = -1L)
                .toJsonString()
        } else {
            NotificationTargetGenerator.generateTargetString(courseNotificationDTO)
        }

        val placeholders = artemisNotification.getNotificationPlaceholders()

        val message: CommunicationMessageEntity = try {
            val content = CommunicationNotificationPlaceholderContent.fromNotificationsPlaceholders(
                type = courseNotificationDTO.notificationType as CommunicationNotificationType,
                notificationPlaceholders = placeholders,
                target = NotificationTargetManager.getCommunicationNotificationTarget(courseNotificationDTO),
            ) ?: return null

            if (isPostFromAppUser(content)) {
                // As a temporary fix for receiving notifications for own posts.
                // See: https://github.com/ls1intum/artemis-android/issues/326
                return null
            }

            if (hasPushCommunication(key.kind, key.id)) {
                updatePushCommunication(
                    kind = key.kind,
                    parentId = key.id,
                    courseTitle = content.courseName,
                    conversationTypeString = content.conversationType?.rawValue
                )
            } else {
                val pushCommunicationEntity = PushCommunicationEntity(
                    kind = key.kind,
                    parentId = key.id,
                    notificationId = generateNotificationId(),
                    notificationTypeString = courseNotificationDTO.notificationType.toString(),
                    courseTitle = content.courseName,
                    containerTitle = content.channelName,
                    targetString = targetString,
                    conversationTypeString = content.conversationType?.rawValue
                )

                insertPushCommunication(pushCommunicationEntity)
            }

            CommunicationMessageEntity(
                communicationKind = key.kind,
                communicationParentId = key.id,
                text = content.messageContent,
                authorId = content.authorId,
                authorName = content.authorName,
                authorImageUrl = content.authorImageUrl,
                date = courseNotificationDTO.creationDate
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error while parsing artemis communication notification", e)
            return null
        }

        insertCommunicationMessage(message)
        return key
    }

    /**
     * Adds a message written by the user to the communication, if it still is the notification with [notificationId].
     * @return true if the message was added.
     */
    @Transaction
    suspend fun insertSelfMessage(
        key: PushCommunicationKey,
        notificationId: Int,
        authorId: String,
        authorName: String,
        authorImageUrl: String?,
        body: String,
        date: Instant
    ): Boolean {
        val communication = findCommunication(key.kind, key.id) ?: return false
        if (communication.notificationId != notificationId) return false

        insertCommunicationMessage(
            CommunicationMessageEntity(
                communicationKind = key.kind,
                communicationParentId = key.id,
                text = body,
                authorId = authorId,
                authorName = authorName,
                authorImageUrl = authorImageUrl,
                date = date
            )
        )
        return true
    }

    @Query("select * from push_communication where kind = :kind and parent_id = :parentId")
    suspend fun getCommunication(kind: PushCommunicationKind, parentId: Long): PushCommunicationEntity

    @Query("select * from push_communication where kind = :kind and parent_id = :parentId")
    suspend fun findCommunication(kind: PushCommunicationKind, parentId: Long): PushCommunicationEntity?

    @Query("select * from push_communication")
    suspend fun getCommunications(): List<PushCommunicationEntity>

    @Query("select * from push_communication_message where communication_kind = :kind and communication_parent_id = :parentId order by id asc")
    suspend fun getCommunicationMessages(
        kind: PushCommunicationKind,
        parentId: Long
    ): List<CommunicationMessageEntity>

    @Query("delete from push_communication where kind = :kind and parent_id = :parentId")
    suspend fun deleteCommunication(kind: PushCommunicationKind, parentId: Long)

    @Query("delete from push_communication_message")
    suspend fun deleteAllCommunicationMessages()

    @Query("delete from push_communication")
    suspend fun deleteAllCommunications()

    /**
     * Deletes all stored communications and their messages, e.g. when the session ends.
     */
    @Transaction
    suspend fun deleteAll() {
        deleteAllCommunicationMessages()
        deleteAllCommunications()
    }
}
