package de.tum.informatics.www1.artemis.native_app.feature.push

import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import kotlinx.coroutines.flow.first

/**
 * Removes the communication notifications and shortcuts of the account and starts a new job to unsubscribe from all
 * notifications for the current server.
 * After calling this method, we can logout or switch server.
 */
suspend fun unsubscribeFromNotifications(
    communicationNotificationManager: CommunicationNotificationManager,
    pushNotificationConfigurationService: PushNotificationConfigurationService,
    pushNotificationJobService: PushNotificationJobService
) {
    // First and regardless of the token, the unsubscription may never run, e.g. without network.
    communicationNotificationManager.clearForLogout()
    pushNotificationConfigurationService.firebaseToken.first()
        ?.let { firebaseToken ->
            pushNotificationJobService.scheduleUnsubscribeFromNotifications(
                firebaseToken = firebaseToken
            )
        }
}