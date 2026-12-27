package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.get

/**
 * Called when the summary of the notifications of a course is dismissed, which dismisses all of them.
 */
class DeleteCourseNotificationsReceiver : BroadcastReceiver(), KoinComponent {

    companion object {
        private const val TAG = "DeleteCourseNotificationsReceiver"
        private const val COURSE_ID = "course_id"

        /**
         * The work is done outside the main thread, which must never wait for the notification manager.
         */
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        internal fun buildPendingIntent(context: Context, token: SessionToken, courseId: Long): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                NotificationSession.requestCode(courseId.hashCode(), token),
                NotificationSession.put(Intent(context, DeleteCourseNotificationsReceiver::class.java), token)
                    .putExtra(COURSE_ID, courseId)
                    // Extras are not part of the identity of a PendingIntent.
                    .setIdentifier("course:$courseId:${NotificationSession.identity(token)}"),
                PendingIntent.FLAG_IMMUTABLE
            )
    }

    override fun onReceive(context: Context, intent: Intent) {
        val courseId = intent.getLongExtra(COURSE_ID, 0)
        if (courseId <= 0L) return
        // The dismissed summary is already gone. A summary of an ended session or of an older app version must not
        // delete the communications of the current session.
        val token = NotificationSession.read(intent) ?: return

        val removedAt = SystemClock.elapsedRealtime()
        val sessionGate: SessionGate = get()
        val communicationNotificationManager: CommunicationNotificationManager = get()
        val pendingResult = goAsync()
        receiverScope.launch {
            try {
                // The dismissal can start the process, whose session is then restored asynchronously.
                if (!sessionGate.awaitReady(BaseCommunicationNotificationReceiver.SESSION_TIMEOUT)) {
                    Log.w(TAG, "The session was not restored in time, the dismissal is ignored")
                    return@launch
                }
                sessionGate.commitIfCurrent(token) {
                    communicationNotificationManager.deleteCourseCommunications(courseId, removedAt)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Could not delete the notifications of the course", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
