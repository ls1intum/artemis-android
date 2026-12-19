package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.save

import android.content.Context
import android.content.Intent
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.SavedPostPostingType
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import org.koin.core.component.get

/**
 * Saves the message a notification shows and, like the iOS app, removes the notification as if it was swiped away.
 */
class SaveMessageReceiver : BaseCommunicationNotificationReceiver() {

    companion object {
        /** The post or reply that the notification shows, see CommunicationMessageEntity.postId. */
        const val POST_ID = "post_id"
    }

    override suspend fun onReceive(
        communicationEntity: PushCommunicationEntity,
        context: Context,
        intent: Intent
    ) {
        val postingType = when (communicationEntity.kind) {
            PushCommunicationKind.CONVERSATION -> SavedPostPostingType.POST
            PushCommunicationKind.THREAD -> SavedPostPostingType.ANSWER
            PushCommunicationKind.CHANNEL_MANAGEMENT -> return
        }

        // Only a message of this notification is saved.
        val postId = intent.getLongExtra(POST_ID, 0)
        val dao = get<PushCommunicationDatabaseProvider>().pushCommunicationDao
        val messages = dao.getCommunicationMessages(communicationEntity.kind, communicationEntity.parentId)
        if (postId <= 0L || messages.none { it.postId == postId }) return

        // The save is enqueued first, so that it is not lost if removing the notification fails.
        SaveMessageWorker.enqueue(context, postId, postingType)
        communicationNotificationManager.deleteCommunication(
            key = communicationEntity.key,
            notificationId = communicationEntity.notificationId
        )
    }
}
