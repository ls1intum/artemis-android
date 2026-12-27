package de.tum.informatics.www1.artemis.native_app.feature.push.session

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import kotlinx.coroutines.flow.first

/**
 * Registers again, if push notifications are enabled for the server, where a session does not pass through the login:
 * - The first start of this app version removes the decryption key.
 * - The server only sends push notifications until the token used for the registration expires, so a renewed token has
 *   to be registered as well.
 */
internal class PushRestoreRegistration(
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val pushNotificationJobService: PushNotificationJobService
) : SessionRestoreHook {

    override suspend fun onRestoredAfterBootstrap(snapshot: SessionSnapshot) = registerIfEnabled(snapshot)

    override suspend fun onCredentialsRenewed(snapshot: SessionSnapshot) = registerIfEnabled(snapshot)

    private suspend fun registerIfEnabled(snapshot: SessionSnapshot) {
        val isEnabled = pushNotificationConfigurationService
            .getArePushNotificationsEnabledFlow(snapshot.token.serverUrl)
            .first()
        if (isEnabled) {
            pushNotificationJobService.scheduleUploadPushNotificationDeviceConfigurationToServer()
        }
    }
}
