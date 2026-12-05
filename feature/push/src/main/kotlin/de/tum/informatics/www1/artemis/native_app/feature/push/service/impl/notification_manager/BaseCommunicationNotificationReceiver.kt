package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

abstract class BaseCommunicationNotificationReceiver : BroadcastReceiver(), KoinComponent {

    companion object {
        private const val TAG = "BaseCommunicationNotificationReceiver"

        /** The kind of the communication entity that this notification belongs to. */
        const val KIND = "kind"

        /** The id of the communication entity that this notification belongs to. */
        const val PARENT_ID = "parent_id"

        /** The Android notification id the communication had when the notification was posted. */
        const val NOTIFICATION_ID = "notification_id"

        /**
         * The work is done outside the main thread, which must never wait for the notification manager.
         */
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    protected val communicationNotificationManager: CommunicationNotificationManager = get()

    override fun onReceive(context: Context, intent: Intent) {
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                handle(context, intent)
            } catch (e: Exception) {
                Log.e(TAG, "Could not handle the notification action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    internal suspend fun handle(context: Context, intent: Intent) {
        val kind = intent.getStringExtra(KIND)
            ?.let { name -> PushCommunicationKind.entries.firstOrNull { it.name == name } }
            ?: return
        val parentId = intent.getLongExtra(PARENT_ID, 0)
        val notificationId = intent.getIntExtra(NOTIFICATION_ID, 0)

        // The communication can already be gone, e.g. when the notification was cleared while this action was pending,
        // or it can belong to a newer notification of the same conversation or thread.
        val pushCommunicationEntity = getCommunication(kind, parentId) ?: return
        if (pushCommunicationEntity.notificationId != notificationId) return

        onReceive(pushCommunicationEntity, context, intent)
    }

    private suspend fun getCommunication(kind: PushCommunicationKind, parentId: Long): PushCommunicationEntity? {
        val pushCommunicationDatabaseProvider: PushCommunicationDatabaseProvider = get()
        return pushCommunicationDatabaseProvider.pushCommunicationDao.findCommunication(kind, parentId)
    }

    abstract suspend fun onReceive(communicationEntity: PushCommunicationEntity, context: Context, intent: Intent)
}
