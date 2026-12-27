package de.tum.informatics.www1.artemis.native_app.feature.push.service

import com.auth0.android.jwt.DecodeException
import com.auth0.android.jwt.JWT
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
     * If the user skipped setting up push notifications on the server, like the iOS app tracks it per institution and
     * user: skipping stores it, registering successfully clears it, turning push notifications off later does not
     * change it. A user without a stored value counts as skipped, like on iOS.
     */
    fun getIsPushNotificationSetupSkippedFlow(serverUrl: String, username: String): Flow<Boolean>

    suspend fun setPushNotificationSetupSkipped(serverUrl: String, username: String, isSkipped: Boolean)

    /**
     * Updates if push notifications have been enabled successfully.
     * If they are enabled, generated the necessary firebase token and uploads the configuration to the server.
     * If disabled, deletes the firebase token and the firebase installation and uploads these changes to the server.
     */
    suspend fun updateArePushNotificationEnabled(
        newIsEnabled: Boolean,
        serverUrl: String,
        authToken: String
    ): PushNotificationUpdateResult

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

enum class PushNotificationUpdateResult {
    Successful,

    /**
     * Google did not provide a token for this device, e.g. without a connection or without Google Play services.
     */
    DeviceNotRegistered,

    /**
     * The settings could not be synchronized.
     */
    Failed
}

/**
 * Leaving the push notification setup without enabling push notifications counts as skipping it.
 */
suspend fun PushNotificationConfigurationService.markPushNotificationSetupSkippedIfDisabled(
    serverUrl: String,
    username: String
) {
    if (!getArePushNotificationsEnabledFlow(serverUrl).first()) {
        setPushNotificationSetupSkipped(serverUrl, username, isSkipped = true)
    }
}

/**
 * A successful registration of this device clears the skipped setup of the user the [authToken] belongs to.
 * Nothing is stored if the user cannot be read from the token.
 */
internal suspend fun PushNotificationConfigurationService.storePushNotificationRegistrationSucceeded(
    serverUrl: String,
    authToken: String
) {
    val username = pushNotificationUsernameOf(authToken) ?: return
    setPushNotificationSetupSkipped(serverUrl, username, isSkipped = false)
}

/**
 * The user of an auth token, read like AccountServiceImpl reads the username, or null if it is no valid JWT.
 */
internal fun pushNotificationUsernameOf(authToken: String): String? = try {
    JWT(authToken).subject.orEmpty()
} catch (_: DecodeException) {
    null
}
