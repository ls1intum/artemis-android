package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete

import android.content.Context
import android.content.Intent
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver

class DeleteNotificationReceiver : BaseCommunicationNotificationReceiver() {

    override suspend fun onReceive(
        token: SessionToken,
        communicationEntity: PushCommunicationEntity,
        context: Context,
        intent: Intent
    ) {
        communicationNotificationManager.deleteCommunication(
            key = communicationEntity.key,
            notificationId = communicationEntity.notificationId
        )
    }
}
