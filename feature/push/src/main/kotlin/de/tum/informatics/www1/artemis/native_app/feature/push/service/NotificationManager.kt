package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification

interface NotificationManager {

    /**
     * @param receivedScope the account scope when the push was received, see
     * [CommunicationNotificationManager.receptionScope].
     */
    suspend fun popNotification(
        context: Context,
        artemisNotification: ArtemisNotification<*>,
        receivedScope: String?
    )
}
