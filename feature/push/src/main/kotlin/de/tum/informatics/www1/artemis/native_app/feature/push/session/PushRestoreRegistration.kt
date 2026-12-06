package de.tum.informatics.www1.artemis.native_app.feature.push.session

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import kotlinx.coroutines.flow.first

/**
 * The first start of this app version removes the decryption key. A session restored on that start never passes
 * through the login, so it registers again if push notifications are enabled for its server.
 */
internal class PushRestoreRegistration(
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val pushNotificationJobService: PushNotificationJobService
) : SessionRestoreHook {

    override suspend fun onRestoredAfterBootstrap(snapshot: SessionSnapshot) {
        val isEnabled = pushNotificationConfigurationService
            .getArePushNotificationsEnabledFlow(snapshot.token.serverUrl)
            .first()
        if (isEnabled) {
            pushNotificationJobService.scheduleUploadPushNotificationDeviceConfigurationToServer()
        }
    }
}
