package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import android.util.Log
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.authTokenOrEmptyString
import de.tum.informatics.www1.artemis.native_app.core.common.defaultInternetWorkRequest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class WorkManagerPushNotificationJobService(
    private val context: Context,
    private val artemisContextProvider: ArtemisContextProvider,
    private val notificationSettingsService: NotificationSettingsService,
    private val inlineUnsubscribeTimeout: Duration = 2.seconds,
    private val workManagerProvider: () -> WorkManager = { WorkManager.getInstance(context) },
) : PushNotificationJobService {

    private companion object {
        private const val TAG = "WorkManagerPushNotificationJobService"

        private const val UPLOAD_PUSH_NOTIFICATION_DEVICE_CONFIGURATION_WORKER_NAME =
            "upload_push_notification_device_configuration"
    }

    private val workManager: WorkManager get() = workManagerProvider()

    override fun scheduleUploadPushNotificationDeviceConfigurationToServer() {
        val request = defaultInternetWorkRequest<UploadPushNotificationDeviceConfigurationWorker>(
            Data.Builder().build()
        )

        workManager
            .beginUniqueWork(
                UPLOAD_PUSH_NOTIFICATION_DEVICE_CONFIGURATION_WORKER_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
            .enqueue()
    }

    override suspend fun cancelPendingUploadPushNotificationDeviceConfigurationToServer() {
        workManager.cancelUniqueWork(UPLOAD_PUSH_NOTIFICATION_DEVICE_CONFIGURATION_WORKER_NAME)
            .result
            .await()
    }

    override suspend fun scheduleUnsubscribeFromNotifications(firebaseToken: String) {
        val artemisContext = artemisContextProvider.stateFlow.value
        val serverUrl = artemisContext.serverUrl
        val authToken = artemisContext.authTokenOrEmptyString

        // The sign-out ends the session of this token right after this, and the server only accepts the
        // unregistration for a live session. So try it now, and leave it to the job only if that fails.
        if (authToken.isNotBlank() && unsubscribeNow(serverUrl, authToken, firebaseToken)) return

        val request = defaultInternetWorkRequest<UnsubscribeFromNotificationsWorker>(
            Data
                .Builder()
                .putString(UnsubscribeFromNotificationsWorker.SERVER_URL_KEY, serverUrl)
                .putString(UnsubscribeFromNotificationsWorker.AUTH_TOKEN_KEY, authToken)
                .putString(UnsubscribeFromNotificationsWorker.FIREBASE_TOKEN_KEY, firebaseToken)
                .build()
        )

        workManager
            .beginUniqueWork(
                UPLOAD_PUSH_NOTIFICATION_DEVICE_CONFIGURATION_WORKER_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
            .enqueue()
    }

    /**
     * Best effort, bounded by [inlineUnsubscribeTimeout].
     * @return true if nothing is left to do: the server unregistered the device, or it answered 401, which
     * means the session is gone and neither this nor a later job can succeed.
     */
    private suspend fun unsubscribeNow(serverUrl: String, authToken: String, firebaseToken: String): Boolean {
        val response = withTimeoutOrNull(inlineUnsubscribeTimeout) {
            notificationSettingsService.unsubscribeFromNotifications(serverUrl, authToken, firebaseToken)
        }

        return when (response) {
            is NetworkResponse.Response -> response.data.value in 200..299
            is NetworkResponse.Failure -> {
                val exception = response.exception
                Log.w(TAG, "Could not unsubscribe directly, leaving it to a job", exception)
                exception is ClientRequestException && exception.response.status == HttpStatusCode.Unauthorized
            }

            null -> {
                Log.w(TAG, "Unsubscribing directly timed out, leaving it to a job")
                false
            }
        }
    }
}
