package de.tum.informatics.www1.artemis.native_app.feature.push

import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import kotlinx.coroutines.flow.first

/**
 * Unsubscribes from all notifications for the current server, see
 * [PushNotificationJobService.scheduleUnsubscribeFromNotifications]. Returns after the server was told, or a
 * short timeout passed, or a job was scheduled. Call this before signing out, because the sign-out ends the
 * session the server needs to accept this. After this method, we can logout or switch server.
 */
suspend fun unsubscribeFromNotifications(
    pushNotificationConfigurationService: PushNotificationConfigurationService,
    pushNotificationJobService: PushNotificationJobService
) {
    pushNotificationConfigurationService.firebaseToken.first()
        ?.let { firebaseToken ->
            pushNotificationJobService.scheduleUnsubscribeFromNotifications(
                firebaseToken = firebaseToken
            )
        }
}