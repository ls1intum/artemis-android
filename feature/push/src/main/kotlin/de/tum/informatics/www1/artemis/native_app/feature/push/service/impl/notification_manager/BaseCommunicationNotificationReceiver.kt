package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get
import org.koin.core.component.inject
import kotlin.time.Duration.Companion.seconds

/**
 * Handles an action of a communication notification only for the session the notification was posted for: loading
 * the communication and acting on it run in one gated commit of that session. The action of a notification of an
 * ended session only cancels the notification.
 */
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

        /**
         * The action can start the process, whose session is then restored asynchronously. A broadcast has to finish
         * within about ten seconds.
         */
        internal val SESSION_TIMEOUT = 5.seconds
    }

    protected val communicationNotificationManager: CommunicationNotificationManager = get()
    private val sessionGate: SessionGate by inject()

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

        // Without a restored session it is unknown whether the notification is outdated, so it is kept.
        if (!sessionGate.awaitReady(SESSION_TIMEOUT)) {
            Log.w(TAG, "The session was not restored in time, the notification action is ignored")
            return
        }

        // Notifications of older app versions name no session, they are treated like those of an ended session.
        val token = NotificationSession.read(intent)
        val isCurrent = token != null && sessionGate.commitIfCurrent(token) {
            // The communication can already be gone, e.g. when the notification was cleared while this action was
            // pending, or it can belong to a newer notification of the same conversation or thread.
            val pushCommunicationEntity = getCommunication(kind, parentId) ?: return@commitIfCurrent
            if (pushCommunicationEntity.notificationId != notificationId) return@commitIfCurrent

            onReceive(token, pushCommunicationEntity, context, intent)
        } != null

        if (!isCurrent && notificationId != 0) {
            NotificationManagerCompat.from(context).cancel(notificationId)
        }
    }

    private suspend fun getCommunication(kind: PushCommunicationKind, parentId: Long): PushCommunicationEntity? {
        val pushCommunicationDatabaseProvider: PushCommunicationDatabaseProvider = get()
        return pushCommunicationDatabaseProvider.pushCommunicationDao.findCommunication(kind, parentId)
    }

    /**
     * Runs inside the gated commit of the session of [token]: only local work (database, notifications, awaited
     * WorkManager enqueues), no network calls and no other gated calls.
     */
    abstract suspend fun onReceive(
        token: SessionToken,
        communicationEntity: PushCommunicationEntity,
        context: Context,
        intent: Intent
    )
}
