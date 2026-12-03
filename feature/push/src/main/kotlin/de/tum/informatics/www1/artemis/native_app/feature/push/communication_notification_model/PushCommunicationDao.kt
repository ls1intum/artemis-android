package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.util.Log
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ChannelManagementNotificationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationTargetGenerator
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.getNotificationPlaceholders
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.parentId
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager.toJsonString
import kotlin.time.Instant

@Dao
interface PushCommunicationDao {

    companion object {
        private const val TAG = "PushCommunicationDao"
    }

    @Query("select exists(select * from push_communication where parent_id = :parentId)")
    suspend fun hasPushCommunication(parentId: Long): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPushCommunication(pushCommunicationEntity: PushCommunicationEntity)

    @Query("update push_communication set course_title = :courseTitle where parent_id = :parentId")
    suspend fun updatePushCommunication(
        parentId: Long,
        courseTitle: String,
    )

    @Insert
    suspend fun insertCommunicationMessage(communicationMessageEntity: CommunicationMessageEntity)

    /**
     * @return The parentId used for the communication and message entities,
     * or null if the notification was not stored and must not be shown.
     */
    @Transaction
    suspend fun insertNotification(
        artemisNotification: ArtemisNotification<CommunicationNotificationType>,
        generateNotificationId: suspend () -> Int,
        isPostFromAppUser: suspend (CommunicationNotificationPlaceholderContent) -> Boolean
    ): Long? {
        val courseNotificationDTO = artemisNotification.courseNotificationDTO
        val isChannelManagement = ChannelManagementNotificationKey.isChannelManagement(courseNotificationDTO.notificationType)
        var parentId = if (isChannelManagement) {
            ChannelManagementNotificationKey.from(courseNotificationDTO) ?: run {
                Log.w(TAG, "Skipping channel notification without notification id")
                return null
            }
        } else {
            artemisNotification.parentId
        }

        // The same event delivered twice must not add a second message.
        if (isChannelManagement && hasPushCommunication(parentId)) return null

        var targetString = NotificationTargetGenerator.generateTargetString(artemisNotification.courseNotificationDTO)

        val placeholders = artemisNotification.getNotificationPlaceholders()

        val message: CommunicationMessageEntity = try {
            val content = CommunicationNotificationPlaceholderContent.fromNotificationsPlaceholders(
                type = artemisNotification.courseNotificationDTO.notificationType as CommunicationNotificationType,
                notificationPlaceholders = placeholders,
                target = NotificationTargetManager.getCommunicationNotificationTarget(artemisNotification.courseNotificationDTO),
            ) ?: return null

            if (artemisNotification.courseNotificationDTO.notificationType is ReplyPostCommunicationNotificationType) {
                // For answer notifications, we set the parentId to the basePostId. This allows to group
                // multiple answer notifications.
                parentId = content.messageId.toLong()

                // We also change the target postId to the basePostId. This allows to navigate to the thread of the post.
                val target = NotificationTargetManager.getCommunicationNotificationTarget(artemisNotification.courseNotificationDTO)
                targetString = target.copy(postId = parentId).toJsonString()
            }

            if (isPostFromAppUser(content)) {
                // As a temporary fix for receiving notifications for own posts.
                // See: https://github.com/ls1intum/artemis-android/issues/326
                return null
            }

            if (hasPushCommunication(parentId)) {
                updatePushCommunication(
                    parentId = parentId,
                    courseTitle = content.courseName
                )
            } else {
                val pushCommunicationEntity = PushCommunicationEntity(
                    parentId = parentId,
                    notificationId = generateNotificationId(),
                    notificationTypeString = artemisNotification.courseNotificationDTO.notificationType.toString(),
                    courseTitle = content.courseName,
                    containerTitle = content.channelName,
                    targetString = targetString,
                    conversationTypeString = content.conversationType?.rawValue
                )

                insertPushCommunication(pushCommunicationEntity)
            }

            CommunicationMessageEntity(
                communicationParentId = parentId,
                text = content.messageContent,
                authorId = content.authorId,
                authorName = content.authorName,
                authorImageUrl = content.authorImageUrl,
                date = artemisNotification.courseNotificationDTO.creationDate
            )
        } catch (e: Exception) {
            Log.e(TAG, "Error while parsing artemis communication notification", e)
            return null
        }

        insertCommunicationMessage(message)
        return parentId
    }

    @Transaction
    suspend fun insertSelfMessage(
        parentId: Long,
        authorLoginName: String,
        authorName: String,
        authorImageUrl: String?,
        body: String,
        date: Instant
    ) {
        if (hasPushCommunication(parentId)) {
            insertCommunicationMessage(
                CommunicationMessageEntity(
                    communicationParentId = parentId,
                    text = body,
                    authorId = authorLoginName,
                    authorName = authorName,
                    authorImageUrl = authorImageUrl,
                    date = date
                )
            )
        }
    }

    @Query("select * from push_communication where parent_id = :parentId")
    suspend fun getCommunication(parentId: Long): PushCommunicationEntity

    @Query("select * from push_communication where parent_id = :parentId")
    suspend fun findCommunication(parentId: Long): PushCommunicationEntity?

    @Query("select * from push_communication_message where communication_parent_id = :parentId order by id asc")
    suspend fun getCommunicationMessages(
        parentId: Long
    ): List<CommunicationMessageEntity>

    @Query("delete from push_communication where parent_id = :parentId")
    suspend fun deleteCommunication(parentId: Long)
}