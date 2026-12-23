package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.LogoutService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushTokenJournal
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Signs an ended session out on the server: removes the push registration of the device, then ends the session. The
 * server only accepts the first for a session that has not ended, so the session is not ended before that is settled.
 */
internal class UnsubscribeFromNotificationsWorker(
    appContext: Context,
    params: WorkerParameters,
    private val notificationSettingsService: NotificationSettingsService,
    private val pushTokenJournal: PushTokenJournal,
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val sessionGate: SessionGate,
    private val logoutService: LogoutService
) :
    CoroutineWorker(appContext, params) {

    internal companion object {
        const val SERVER_URL_KEY = "server_url"
        const val LOGIN_NAME_KEY = "login_name"
        const val AUTH_TOKEN_KEY = "auth_token"
        const val FIREBASE_TOKEN_KEY = "firebase_token"
        const val TOKEN_HASH_KEY = "token_hash"
        const val OPERATION_ID_KEY = "operation_id"

        private const val TAG = "UnsubscribeFromNotificationsWorker"

        private val SESSION_TIMEOUT = 10.seconds
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Executing unsubscribe job")

        val serverUrl = inputData.getString(SERVER_URL_KEY)
        val authToken = inputData.getString(AUTH_TOKEN_KEY)
        if (serverUrl == null || authToken == null) return Result.failure()

        // Without a firebase token the device was never registered.
        val firebaseToken = inputData.getString(FIREBASE_TOKEN_KEY)
        val unsubscribeResult =
            if (firebaseToken == null) Result.success() else unsubscribe(serverUrl, authToken, firebaseToken)
        if (unsubscribeResult == Result.retry()) return unsubscribeResult

        val logoutResult = logoutService.logout(serverUrl, authToken).toUnsubscribeWorkerResult()
        Log.d(TAG, "Logout on the server finished with $logoutResult")
        return if (logoutResult == Result.retry()) logoutResult else unsubscribeResult
    }

    private suspend fun unsubscribe(serverUrl: String, authToken: String, firebaseToken: String): Result {
        val tokenHash = inputData.getString(TOKEN_HASH_KEY)
        val operationId = inputData.getString(OPERATION_ID_KEY)
        // Already confirmed when only the logout is retried: a new login may have registered the device again.
        val isConfirmed = tokenHash != null && operationId != null &&
                operationId !in pushTokenJournal.outstandingUnsubscribes()[tokenHash].orEmpty()
        if (isConfirmed) return Result.success()

        val result = if (isRegistrationReused(serverUrl)) {
            ListenableWorker.Result.success()
        } else {
            notificationSettingsService
                .unsubscribeFromNotifications(serverUrl, authToken, firebaseToken)
                .toUnsubscribeWorkerResult()
        }
        Log.d(TAG, "Unsubscribe finished with $result")

        // Only a confirmed or unnecessary unsubscribe settles the operation, a failure leaves its outcome uncertain.
        if (result == ListenableWorker.Result.success() && tokenHash != null && operationId != null) {
            pushTokenJournal.acknowledgeUnsubscribe(tokenHash, operationId)
        }
        return result
    }

    /**
     * This work can run late, e.g. because the server could not be reached. If the same user has signed in again in the
     * meantime, the server would remove the registration of the new session.
     */
    private suspend fun isRegistrationReused(serverUrl: String): Boolean {
        // Work of an older app version does not name its user.
        val loginName = inputData.getString(LOGIN_NAME_KEY) ?: return false
        // Without an answer in time no session is admitted.
        val current = withTimeoutOrNull(SESSION_TIMEOUT) { sessionGate.awaitSnapshot() }?.token
        return current?.serverUrl == serverUrl && current.loginName == loginName &&
                pushNotificationConfigurationService.getArePushNotificationsEnabledFlow(serverUrl).first()
    }
}
