package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import kotlinx.coroutines.flow.first
import java.util.UUID

/**
 * Ends the push notifications of a session: unregisters the device from the server if the credentials are still
 * available, and removes the decryption key, the shown notifications, the stored communications and pending actions.
 */
internal class PushSessionEndCleanup(
    private val context: Context,
    private val pushNotificationJobService: PushNotificationJobService,
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val pushTokenJournal: PushTokenJournal,
    private val dbProvider: PushCommunicationDatabaseProvider
) : SessionEndCleanup {

    companion object {
        const val ID = "push"
    }

    override val id: String = ID

    override val order: Int = 10

    override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) {
        pushNotificationJobService.cancelPendingUploadPushNotificationDeviceConfigurationToServer()

        val firebaseToken = pushNotificationConfigurationService.firebaseToken.first()
        if (firebaseToken != null) {
            val tokenHash = hashFirebaseToken(firebaseToken)
            if (authToken != null) {
                val operationId = UUID.randomUUID().toString()
                // Write-ahead: an operation that may have been enqueued is always known.
                pushTokenJournal.recordOutstandingUnsubscribe(tokenHash, operationId)
                pushNotificationJobService.scheduleUnsubscribeFromNotifications(
                    serverUrl = ended.serverUrl,
                    loginName = ended.loginName,
                    authToken = authToken,
                    firebaseToken = firebaseToken,
                    operationId = operationId
                )
            } else {
                // Without credentials the registration cannot be removed from the server.
                pushTokenJournal.markTainted(tokenHash)
            }
        }

        removeLocalState()
    }

    override suspend fun hardPurge() {
        pushNotificationJobService.cancelPendingUploadPushNotificationDeviceConfigurationToServer()
        pushNotificationConfigurationService.firebaseToken.first()?.let { firebaseToken ->
            pushTokenJournal.markTainted(hashFirebaseToken(firebaseToken))
        }
        removeLocalState()
    }

    private suspend fun removeLocalState() {
        pushNotificationConfigurationService.deleteAESKey()
        // Cancels the communication notifications and their course summaries.
        NotificationManagerCompat.from(context).cancelAll()
        dbProvider.pushCommunicationDao.deleteAll()
        pushNotificationJobService.cancelNotificationActionWork()
    }
}
