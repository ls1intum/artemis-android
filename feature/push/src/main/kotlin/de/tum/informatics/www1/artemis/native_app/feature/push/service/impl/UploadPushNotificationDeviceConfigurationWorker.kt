package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushRegistrationCoordinator
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

internal class UploadPushNotificationDeviceConfigurationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val sessionGate: SessionGate,
    private val pushRegistrationCoordinator: PushRegistrationCoordinator
) : CoroutineWorker(appContext, params) {

    companion object {
        private const val TAG = "UploadPushNotificationDeviceConfigurationWorker"

        private val SESSION_TIMEOUT = 10.seconds
    }

    override suspend fun doWork(): Result {
        var isLoggedOut = false
        // In a process started for this work the session is restored asynchronously.
        val snapshot = withTimeoutOrNull(SESSION_TIMEOUT) {
            sessionGate.awaitSnapshot().also { isLoggedOut = it == null }
        }
        if (snapshot == null) {
            if (isLoggedOut) {
                Log.e(TAG, "User is not logged in. Cannot upload token.")
                return Result.failure()
            }
            return Result.retry()
        }

        return when (pushRegistrationCoordinator.registerIfEnabled(snapshot)) {
            PushRegistrationCoordinator.Result.REGISTERED,
            PushRegistrationCoordinator.Result.NOT_ENABLED -> Result.success()

            // Network request failed, try again!
            PushRegistrationCoordinator.Result.NETWORK_FAILED -> Result.retry()

            PushRegistrationCoordinator.Result.STALE,
            PushRegistrationCoordinator.Result.FIREBASE_FAILED -> Result.failure()
        }
    }
}
