package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.toConversationActionWorkerResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

class MuteConversationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val artemisContextProvider: ArtemisContextProvider,
    private val conversationService: ConversationService,
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_COURSE_ID = "course_id"
        const val KEY_CONVERSATION_ID = "conversation_id"

        private val LOGIN_TIMEOUT = 10.seconds
    }

    override suspend fun doWork(): Result {
        return withContext(Dispatchers.IO) {
            val courseId = inputData.getLong(KEY_COURSE_ID, -1)
            val conversationId = inputData.getLong(KEY_CONVERSATION_ID, -1)

            if (courseId == -1L || conversationId == -1L) {
                return@withContext Result.failure()
            }

            // In a process started for this work the login is restored asynchronously.
            val artemisContext = withTimeoutOrNull(LOGIN_TIMEOUT) {
                artemisContextProvider.stateFlow.filterIsInstance<ArtemisContext.LoggedIn>().first()
            } ?: return@withContext if (artemisContextProvider.stateFlow.value is ArtemisContextImpl.Empty) {
                Result.retry()
            } else {
                // The user is logged out, retrying would not help.
                Result.failure()
            }

            conversationService.markConversationMuted(
                courseId = courseId,
                conversationId = conversationId,
                muted = true,
                authToken = artemisContext.authToken,
                serverUrl = artemisContext.serverUrl
            ).toConversationActionWorkerResult()
        }
    }
}
