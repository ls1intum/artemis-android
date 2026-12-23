package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import de.tum.informatics.www1.artemis.native_app.core.common.defaultInternetWorkRequest
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkConversationAsReadWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.UpdateReplyNotificationWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.session.hashFirebaseToken
import kotlinx.coroutines.guava.await

internal class WorkManagerPushNotificationJobService(
    private val context: Context
) : PushNotificationJobService {

    internal companion object {
        private const val UPLOAD_PUSH_NOTIFICATION_DEVICE_CONFIGURATION_WORKER_NAME =
            "upload_push_notification_device_configuration"

        private const val UNSUBSCRIBE_FROM_NOTIFICATIONS_WORKER_NAME = "unsubscribe_from_notifications"

        /**
         * WorkManager tags every request with the class name of its worker.
         */
        private val NOTIFICATION_ACTION_WORKER_TAGS = listOf(
            UpdateReplyNotificationWorker::class.java.name,
            MarkConversationAsReadWorker::class.java.name,
            MuteConversationWorker::class.java.name
        )

        fun unsubscribeWorkName(
            serverUrl: String,
            loginName: String,
            tokenHash: String,
            operationId: String
        ): String = listOf(UNSUBSCRIBE_FROM_NOTIFICATIONS_WORKER_NAME, serverUrl, loginName, tokenHash, operationId)
            .joinToString(separator = "|")
    }

    private val workManager: WorkManager get() = WorkManager.getInstance(context)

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

    override suspend fun scheduleSignOutOnServer(
        serverUrl: String,
        loginName: String,
        authToken: String,
        firebaseToken: String?,
        operationId: String
    ) {
        val tokenHash = firebaseToken?.let { hashFirebaseToken(it) }
        val request = defaultInternetWorkRequest<UnsubscribeFromNotificationsWorker>(
            Data
                .Builder()
                .putString(UnsubscribeFromNotificationsWorker.SERVER_URL_KEY, serverUrl)
                .putString(UnsubscribeFromNotificationsWorker.LOGIN_NAME_KEY, loginName)
                .putString(UnsubscribeFromNotificationsWorker.AUTH_TOKEN_KEY, authToken)
                .putString(UnsubscribeFromNotificationsWorker.FIREBASE_TOKEN_KEY, firebaseToken)
                .putString(UnsubscribeFromNotificationsWorker.TOKEN_HASH_KEY, tokenHash)
                .putString(UnsubscribeFromNotificationsWorker.OPERATION_ID_KEY, operationId)
                .build()
        )

        // Own unique work per operation: it must neither replace a registration nor another unsubscribe.
        workManager
            .beginUniqueWork(
                unsubscribeWorkName(serverUrl, loginName, tokenHash.orEmpty(), operationId),
                ExistingWorkPolicy.KEEP,
                request
            )
            .enqueue()
            .result
            .await()
    }

    override suspend fun cancelNotificationActionWork() {
        NOTIFICATION_ACTION_WORKER_TAGS.forEach { tag ->
            workManager.cancelAllWorkByTag(tag).result.await()
        }
    }
}
