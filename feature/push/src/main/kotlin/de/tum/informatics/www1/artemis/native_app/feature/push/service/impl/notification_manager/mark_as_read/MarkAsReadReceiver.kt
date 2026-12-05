package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read

import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver

/**
 * onReceive will be called by the mark as read action of the notification.
 * This receiver schedules a reply job to upload the reply.
 */
class MarkAsReadReceiver : BaseCommunicationNotificationReceiver() {

    override suspend fun onReceive(
        communicationEntity: PushCommunicationEntity,
        context: Context,
        intent: Intent
    ) {
        val metisContext = communicationEntity.target.metisContext
        when (communicationEntity.kind) {
            PushCommunicationKind.CONVERSATION -> {
                // The whole conversation is read, so its threads are cleared as well.
                val isCurrent = communicationNotificationManager.deleteConversationCommunicationsOf(
                    key = communicationEntity.key,
                    notificationId = communicationEntity.notificationId
                )
                if (isCurrent) {
                    enqueueMarkConversationAsReadWorker(
                        metisContext = metisContext,
                        context = context
                    )
                }
            }

            // New thread replies do not increase a conversation's unread count, so we don't need to mark them as read.
            // Other unread messages of the conversation stay visible.
            PushCommunicationKind.THREAD,
            PushCommunicationKind.CHANNEL_MANAGEMENT -> communicationNotificationManager.deleteCommunication(
                key = communicationEntity.key,
                notificationId = communicationEntity.notificationId
            )
        }
    }

    private fun enqueueMarkConversationAsReadWorker(
        metisContext: MetisContext.Conversation,
        context: Context
    ) {
        val markAsReadWorkRequest = OneTimeWorkRequestBuilder<MarkConversationAsReadWorker>()
            .setInputData(
                workDataOf(
                    MarkConversationAsReadWorker.KEY_COURSE_ID to metisContext.courseId,
                    MarkConversationAsReadWorker.KEY_CONVERSATION_ID to metisContext.conversationId
                )
            )
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()

        WorkManager.getInstance(context).enqueue(markAsReadWorkRequest)
    }
}
