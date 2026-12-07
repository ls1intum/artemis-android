package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import androidx.work.ListenableWorker
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import java.io.IOException

/**
 * Maps the response of an unsubscribe request: network errors, timeouts, rate limits and server errors are retried,
 * every other rejection (e.g. 401, 403, 404) would fail again and is not.
 */
fun NetworkResponse<HttpStatusCode>.toUnsubscribeWorkerResult(): ListenableWorker.Result {
    return when (this) {
        is NetworkResponse.Response -> when {
            data.isSuccess() -> ListenableWorker.Result.success()
            data.isRetryable() -> ListenableWorker.Result.retry()
            else -> ListenableWorker.Result.failure()
        }

        is NetworkResponse.Failure -> exception.toWorkerResult()
    }
}

/**
 * Maps the response of a conversation action: network errors, timeouts, rate limits and server errors are
 * retried, every other rejection (e.g. 401, 403, 404) would fail again and is not.
 */
fun NetworkResponse<Boolean>.toConversationActionWorkerResult(): ListenableWorker.Result {
    return when (this) {
        is NetworkResponse.Response -> if (data) {
            ListenableWorker.Result.success()
        } else ListenableWorker.Result.failure()

        is NetworkResponse.Failure -> exception.toWorkerResult()
    }
}

private fun Exception.toWorkerResult(): ListenableWorker.Result = when (this) {
    is ResponseException -> if (response.status.isRetryable()) {
        ListenableWorker.Result.retry()
    } else ListenableWorker.Result.failure()

    is IOException -> ListenableWorker.Result.retry()
    else -> ListenableWorker.Result.failure()
}

private fun HttpStatusCode.isRetryable(): Boolean =
    this == HttpStatusCode.RequestTimeout || this == HttpStatusCode.TooManyRequests || value >= 500
