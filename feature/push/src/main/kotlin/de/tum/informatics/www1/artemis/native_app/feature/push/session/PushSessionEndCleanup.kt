package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationShortcuts
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import kotlinx.coroutines.flow.first
import java.util.UUID

/**
 * Ends the push notifications of a session: if the credentials are still available, unregisters the device from the
 * server and then ends the session there, and removes the decryption key, the shown notifications, the conversation
 * shortcuts, the stored communications, the images shown in notifications and pending actions.
 */
internal class PushSessionEndCleanup(
    private val context: Context,
    private val pushNotificationJobService: PushNotificationJobService,
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val pushTokenJournal: PushTokenJournal,
    private val dbProvider: PushCommunicationDatabaseProvider,
    private val shortcutPublisher: ShortcutPublisher,
    private val imageFiles: NotificationImageFiles,
    private val pdfPreviews: NotificationPdfPreviews
) : SessionEndCleanup {

    companion object {
        const val ID = "push"
    }

    override val id: String = ID

    override val order: Int = 10

    override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) {
        pushNotificationJobService.cancelPendingUploadPushNotificationDeviceConfigurationToServer()

        val firebaseToken = pushNotificationConfigurationService.firebaseToken.first()
        val tokenHash = firebaseToken?.let { hashFirebaseToken(it) }
        if (authToken != null) {
            val operationId = UUID.randomUUID().toString()
            if (tokenHash != null) {
                // Write-ahead: an operation that may have been enqueued is always known.
                pushTokenJournal.recordOutstandingUnsubscribe(tokenHash, operationId)
            }
            pushNotificationJobService.scheduleSignOutOnServer(
                serverUrl = ended.serverUrl,
                loginName = ended.loginName,
                authToken = authToken,
                firebaseToken = firebaseToken,
                operationId = operationId
            )
        } else if (tokenHash != null) {
            // Without credentials the registration cannot be removed from the server.
            pushTokenJournal.markTainted(tokenHash)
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
        CommunicationNotificationSummary.forgetAll()
        dbProvider.pushCommunicationDao.deleteAll()
        pushNotificationJobService.cancelNotificationActionWork()
        // The shortcuts show the names and avatars of the people the user wrote with, also in the launcher.
        ConversationShortcuts(context, shortcutPublisher).removeAll()
        // The renders end first, so that none of them leaves a preview behind.
        pdfPreviews.deleteAll()
        imageFiles.deleteAll()
    }
}
