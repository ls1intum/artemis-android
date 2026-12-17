package de.tum.informatics.www1.artemis.native_app.feature.push.service

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.crypto.SecretKey

/**
 * Service that handles the persistent, device-related configurations of push notifications which
 * need to be kept in sync between client and server.
 */
interface PushNotificationConfigurationService {

    /**
     * May return null if no firebase token has been set yet.
     */
    val firebaseToken: Flow<String?>

    fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean>

    /**
     * If the user skipped setting up push notifications for the server, like the iOS app tracks it: skipping stores
     * it, enabling push notifications successfully clears it, turning them off later does not change it.
     * Without a stored value, the setup counts as skipped while push notifications are not enabled.
     */
    fun getIsPushNotificationSetupSkippedFlow(serverUrl: String): Flow<Boolean>

    /**
     * Stores that the user skipped setting up push notifications for the server.
     */
    suspend fun setPushNotificationSetupSkipped(serverUrl: String)

    /**
     * Updates if push notifications have been enabled successfully.
     * If they are enabled, generated the necessary firebase token and uploads the configuration to the server.
     * If disabled, deletes the firebase token and the firebase installation and uploads these changes to the server.
     * @return if the synchronization was successful.
     */
    suspend fun updateArePushNotificationEnabled(
        newIsEnabled: Boolean,
        serverUrl: String,
        authToken: String
    ): Boolean

    /**
     * @return the current aes key or null if no key has been set yet.
     */
    suspend fun getCurrentAESKey(): SecretKey?

    suspend fun storeAESKey(key: SecretKey)

    suspend fun storeFirebaseToken(token: String?)
}

/**
 * Leaving the push notification setup without enabling push notifications counts as skipping it.
 */
suspend fun PushNotificationConfigurationService.markPushNotificationSetupSkippedIfDisabled(serverUrl: String) {
    if (!getArePushNotificationsEnabledFlow(serverUrl).first()) {
        setPushNotificationSetupSkipped(serverUrl)
    }
}
