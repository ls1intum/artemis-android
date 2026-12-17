package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushTokenJournal

internal class UnsubscribeFromNotificationsWorker(
    appContext: Context,
    params: WorkerParameters,
    private val notificationSettingsService: NotificationSettingsService,
    private val pushTokenJournal: PushTokenJournal
) :
    CoroutineWorker(appContext, params) {

    internal companion object {
        const val SERVER_URL_KEY = "server_url"
        const val AUTH_TOKEN_KEY = "auth_token"
        const val FIREBASE_TOKEN_KEY = "firebase_token"
        const val TOKEN_HASH_KEY = "token_hash"
        const val OPERATION_ID_KEY = "operation_id"

        private const val TAG = "UnsubscribeFromNotificationsWorker"
    }

    override suspend fun doWork(): Result {
        Log.d(TAG, "Executing unsubscribe job")

        val serverUrl = inputData.getString(SERVER_URL_KEY)
        val authToken = inputData.getString(AUTH_TOKEN_KEY)
        val firebaseToken = inputData.getString(FIREBASE_TOKEN_KEY)
        if (serverUrl == null || authToken == null || firebaseToken == null) return Result.failure()

        val result = notificationSettingsService
            .unsubscribeFromNotifications(serverUrl, authToken, firebaseToken)
            .toUnsubscribeWorkerResult()
        Log.d(TAG, "Unsubscribe finished with $result")

        // Only a confirmed unsubscribe settles the operation, a failure leaves its outcome uncertain.
        val tokenHash = inputData.getString(TOKEN_HASH_KEY)
        val operationId = inputData.getString(OPERATION_ID_KEY)
        if (result == ListenableWorker.Result.success() && tokenHash != null && operationId != null) {
            pushTokenJournal.acknowledgeUnsubscribe(tokenHash, operationId)
        }
        return result
    }
}
