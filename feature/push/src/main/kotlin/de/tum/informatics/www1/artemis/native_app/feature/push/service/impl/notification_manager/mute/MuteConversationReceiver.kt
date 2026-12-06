package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute

import android.content.Context
import android.content.Intent
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Data
import androidx.work.WorkManager
import androidx.work.await
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionWork.putSessionToken
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver

class MuteConversationReceiver : BaseCommunicationNotificationReceiver() {

    override suspend fun onReceive(
        token: SessionToken,
        communicationEntity: PushCommunicationEntity,
        context: Context,
        intent: Intent
    ) {
        // The whole conversation is muted, so all of its notifications are cleared.
        val isCurrent = communicationNotificationManager.deleteConversationCommunicationsOf(
            key = communicationEntity.key,
            notificationId = communicationEntity.notificationId
        )
        if (isCurrent) {
            enqueueMuteConversationWorker(
                token = token,
                metisContext = communicationEntity.target.metisContext,
                context = context
            )
        }
    }

    private suspend fun enqueueMuteConversationWorker(
        token: SessionToken,
        metisContext: MetisContext.Conversation,
        context: Context
    ) {
        val muteWorkRequest = OneTimeWorkRequestBuilder<MuteConversationWorker>()
            .setInputData(
                Data.Builder()
                    .putSessionToken(token)
                    .putLong(MuteConversationWorker.KEY_COURSE_ID, metisContext.courseId)
                    .putLong(MuteConversationWorker.KEY_CONVERSATION_ID, metisContext.conversationId)
                    .build()
            )
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()

        WorkManager.getInstance(context).enqueue(muteWorkRequest).await()
    }
}
