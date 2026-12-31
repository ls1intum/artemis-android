package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/**
 * Removes a general notification from the group of its course when it is dismissed, has expired or is marked as read,
 * so that the summary of the course lists only what is shown and goes with the last notification. Marking as read is
 * local, the server is not told.
 */
class GeneralNotificationDismissReceiver : BroadcastReceiver(), KoinComponent {

    companion object {
        private const val TAG = "GeneralNotificationDismissReceiver"
        private const val COURSE_ID = "course_id"
        private const val NOTIFICATION_ID = "notification_id"

        const val ACTION_DISMISSED = "dismissed"
        const val ACTION_MARK_AS_READ = "mark_as_read"

        /**
         * The work is done outside the main thread, which must never wait for the notification manager.
         */
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /**
         * @param action keeps the intents of a notification apart, the delete intent and the action.
         */
        internal fun buildPendingIntent(
            context: Context,
            token: SessionToken,
            courseId: Long,
            notificationId: Int,
            action: String
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                NotificationSession.requestCode(notificationId, token),
                NotificationSession.put(Intent(context, GeneralNotificationDismissReceiver::class.java), token)
                    .putExtra(COURSE_ID, courseId)
                    .putExtra(NOTIFICATION_ID, notificationId)
                    // Extras are not part of the identity of a PendingIntent.
                    .setIdentifier("general:$action:$notificationId:${NotificationSession.identity(token)}"),
                PendingIntent.FLAG_IMMUTABLE
            )
    }

    override fun onReceive(context: Context, intent: Intent) {
        val courseId = intent.getLongExtra(COURSE_ID, 0)
        val notificationId = intent.getIntExtra(NOTIFICATION_ID, 0)
        if (notificationId == 0) return
        // The end of a session removes its notifications and summaries, nothing is left to do for them.
        val token = NotificationSession.read(intent) ?: return

        val sessionGate: SessionGate = get()
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                // The dismissal can start the process, whose session is then restored asynchronously.
                if (!sessionGate.awaitReady(BaseCommunicationNotificationReceiver.SESSION_TIMEOUT)) {
                    Log.w(TAG, "The session was not restored in time, the dismissal is ignored")
                    return@launch
                }
                sessionGate.commitIfCurrent(token) {
                    CommunicationNotificationSummary.removeChild(
                        context = context,
                        token = token,
                        courseId = courseId,
                        notificationId = notificationId,
                        activeNotifications = ActiveNotificationsProvider.system(context)
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Could not remove the notification", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
