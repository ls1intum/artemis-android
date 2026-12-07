package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionWork
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionWork.awaitOwner
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.toConversationActionWorkerResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MuteConversationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val sessionGate: SessionGate,
    private val conversationService: ConversationService,
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_COURSE_ID = "course_id"
        const val KEY_CONVERSATION_ID = "conversation_id"
    }

    override suspend fun doWork(): Result {
        return withContext(Dispatchers.IO) {
            val courseId = inputData.getLong(KEY_COURSE_ID, -1)
            val conversationId = inputData.getLong(KEY_CONVERSATION_ID, -1)

            if (courseId == -1L || conversationId == -1L) {
                return@withContext Result.failure()
            }

            // In a process started for this work the session is restored asynchronously. The work only runs for the
            // session that scheduled it, with that session's credentials.
            val session = when (val owner = sessionGate.awaitOwner(inputData)) {
                is SessionWork.Owner.Current -> owner.snapshot
                SessionWork.Owner.NotReady -> return@withContext Result.retry()
                // Work of an older app version or of an ended session, retrying would not help.
                SessionWork.Owner.Foreign -> return@withContext Result.failure()
            }

            // The session may have ended since the work was validated, its credentials must not be used anymore.
            if (!sessionGate.isCurrent(session.token)) return@withContext Result.failure()

            conversationService.markConversationMuted(
                courseId = courseId,
                conversationId = conversationId,
                muted = true,
                authToken = session.authToken,
                serverUrl = session.token.serverUrl
            ).toConversationActionWorkerResult()
        }
    }
}
