package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.save

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.authTokenOrEmptyString
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.saved_posts.service.SavedPostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.SavedPostPostingType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * Saves a message from its notification. The server answers a second save of the same post like the first one.
 */
class SaveMessageWorker(
    appContext: Context,
    params: WorkerParameters,
    private val artemisContextProvider: ArtemisContextProvider,
    private val savedPostService: SavedPostService,
) : CoroutineWorker(appContext, params) {

    companion object {
        const val KEY_POST_ID = "post_id"
        const val KEY_POSTING_TYPE = "posting_type"

        /** The save is given up after this many failed attempts, e.g. when the user was logged out. */
        internal const val MAX_ATTEMPTS = 5

        fun enqueue(context: Context, postId: Long, postingType: SavedPostPostingType) {
            val request = OneTimeWorkRequestBuilder<SaveMessageWorker>()
                .setInputData(
                    workDataOf(
                        KEY_POST_ID to postId,
                        KEY_POSTING_TYPE to postingType.name
                    )
                )
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
                .build()

            // Tapping save twice saves the message once.
            WorkManager.getInstance(context)
                .enqueueUniqueWork("save:${postingType.name}:$postId", ExistingWorkPolicy.KEEP, request)
        }
    }

    override suspend fun doWork(): Result {
        return withContext(Dispatchers.IO) {
            val postId = inputData.getLong(KEY_POST_ID, -1)
            val postingType = inputData.getString(KEY_POSTING_TYPE)
                ?.let { name -> SavedPostPostingType.entries.firstOrNull { it.name == name } }

            if (postId <= 0L || postingType == null) {
                return@withContext Result.failure()
            }

            val artemisContext = artemisContextProvider.stateFlow.value
            val response = savedPostService.savePost(
                postId = postId,
                postType = postingType,
                authToken = artemisContext.authTokenOrEmptyString,
                serverUrl = artemisContext.serverUrl
            )

            when (response) {
                is NetworkResponse.Response -> Result.success()
                is NetworkResponse.Failure ->
                    if (runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry() else Result.failure()
            }
        }
    }
}
