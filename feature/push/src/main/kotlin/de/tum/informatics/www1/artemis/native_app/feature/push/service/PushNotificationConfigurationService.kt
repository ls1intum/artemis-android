package de.tum.informatics.www1.artemis.native_app.feature.push.service

import kotlinx.coroutines.flow.Flow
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
     * Only stores the preference. Registering and unregistering the device is done by the
     * [de.tum.informatics.www1.artemis.native_app.feature.push.session.PushRegistrationCoordinator].
     */
    suspend fun setArePushNotificationsEnabled(serverUrl: String, isEnabled: Boolean)

    /**
     * @return the current aes key or null if no key has been set yet.
     */
    suspend fun getCurrentAESKey(): SecretKey?

    suspend fun storeAESKey(key: SecretKey)

    /**
     * Deletes the AES key, notifications encrypted with it can no longer be read.
     */
    suspend fun deleteAESKey()

    suspend fun storeFirebaseToken(token: String?)
}
