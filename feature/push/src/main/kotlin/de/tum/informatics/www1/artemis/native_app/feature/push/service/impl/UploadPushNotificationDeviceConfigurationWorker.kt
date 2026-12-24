package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.firebase.messaging.FirebaseMessaging
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProvider
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.storePushNotificationRegistrationSucceeded
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await

internal class UploadPushNotificationDeviceConfigurationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val notificationConfigurationService: PushNotificationConfigurationService,
    private val notificationSettingsService: NotificationSettingsService,
    private val serverConfigurationService: ServerConfigurationService,
    private val accountService: AccountService,
    private val appVersionProvider: AppVersionProvider,
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "UploadPushNotificationDeviceConfigurationWorker"
    }

    override suspend fun doWork(): Result {
        // The user may have turned push notifications off since this job was scheduled.
        if (!arePushNotificationsEnabled(serverConfigurationService.serverUrl.first())) return Result.success()

        val token = try {
            FirebaseMessaging
                .getInstance()
                .token
                .await()
        } catch (e: Exception) {
            Log.e(TAG, "Could not get firebase token", e)
            return Result.retry()
        }

        val authToken = when (val authData = accountService.authenticationData.first()) {
            is AccountService.AuthenticationData.LoggedIn -> authData.authToken
            AccountService.AuthenticationData.NotLoggedIn -> {
                Log.e(TAG, "User is not logged in. Cannot upload token.")
                return Result.failure()
            }
        }

        // Read again, the user may have signed in to another server while waiting for the firebase token.
        val serverUrl = serverConfigurationService.serverUrl.first()
        if (!arePushNotificationsEnabled(serverUrl)) return Result.success()

        val secretKeyResponse = notificationSettingsService
            .uploadPushNotificationDeviceConfigurationsToServer(
                serverUrl = serverUrl,
                authToken = authToken,
                firebaseToken = token,
                appVersion = appVersionProvider.appVersion.normalized
            )

        return when (secretKeyResponse) {
            // Network request failed, try again!
            is NetworkResponse.Failure -> Result.retry()
            is NetworkResponse.Response -> {
                // Needed to unsubscribe this device later
                notificationConfigurationService.storeFirebaseToken(token)
                notificationConfigurationService.storeAESKey(secretKeyResponse.data)
                notificationConfigurationService.storePushNotificationRegistrationSucceeded(serverUrl, authToken)
                Result.success()
            }
        }
    }

    private suspend fun arePushNotificationsEnabled(serverUrl: String): Boolean =
        notificationConfigurationService.getArePushNotificationsEnabledFlow(serverUrl).first()
}