package de.tum.informatics.www1.artemis.native_app.core.ui.common

import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.SignalWifiOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.data.ContentNotFoundException
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.service.StudentReviewHttpException
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import io.ktor.client.plugins.ResponseException
import io.ktor.http.HttpStatusCode
import java.io.IOException

/**
 * The missing connection is only shown when the server could not be reached, not when it answered with an error, e.g.
 * because the content does not exist.
 */
fun defaultFailureImageVector(dataState: DataState<*>?): ImageVector =
    if (dataState is DataState.Failure && dataState.throwable !is IOException) {
        Icons.Outlined.ErrorOutline
    } else {
        Icons.Outlined.SignalWifiOff
    }

/**
 * Names the cause of a failure, or null if it is not known.
 */
@Composable
fun failureCause(dataState: DataState<*>?): String? {
    val throwable = (dataState as? DataState.Failure)?.throwable ?: return null
    val status = throwable.httpStatus
    val text = when {
        status == HttpStatusCode.Forbidden.value -> R.string.basic_data_state_ui_cause_no_access
        status == HttpStatusCode.NotFound.value -> R.string.basic_data_state_ui_cause_not_found
        status != null && status >= HttpStatusCode.InternalServerError.value -> R.string.basic_data_state_ui_cause_server
        throwable is IOException -> R.string.basic_data_state_ui_cause_no_connection
        else -> return null
    }
    return stringResource(text)
}

/**
 * The server gives the same answer again if the user has no access or if the content does not exist.
 */
fun canRetryHelp(dataState: DataState<*>?): Boolean =
    (dataState as? DataState.Failure)?.throwable?.httpStatus !in
            listOf(HttpStatusCode.Forbidden.value, HttpStatusCode.NotFound.value)

private val Throwable.httpStatus: Int?
    get() = when (this) {
        is ResponseException -> response.status.value
        is StudentReviewHttpException -> status
        is ContentNotFoundException -> HttpStatusCode.NotFound.value
        else -> null
    }

/**
 * Displays ui for each data state.
 * For loading, a progress bar with text on top of it
 * For suspended and failure, text with a try again button.
 */
@Composable
inline fun <T> BasicDataStateUi(
    modifier: Modifier,
    dataState: DataState<T>?,
    loadingText: String = stringResource(R.string.basic_data_state_ui_loading),
    failureText: String = stringResource(R.string.basic_data_state_ui_failure),
    retryButtonText: String = stringResource(R.string.basic_data_state_ui_retry),
    failureImageVector: ImageVector = defaultFailureImageVector(dataState),
    showRetryButton: Boolean = canRetryHelp(dataState),
    enablePullToRefresh: Boolean = true,
    isRefreshing: Boolean = dataState is DataState.Loading,
    noinline onClickRetry: () -> Unit,
    crossinline successUi: @Composable (BoxScope.(data: T) -> Unit)
) {
    val pullToRefreshState = rememberPullToRefreshState()

    if (enablePullToRefresh) {
        PullToRefreshBox(
            modifier = modifier,
            isRefreshing = isRefreshing,
            onRefresh = onClickRetry,
            state = pullToRefreshState,
            indicator = {
                Indicator(
                    modifier = Modifier.align(Alignment.TopCenter),
                    isRefreshing = isRefreshing,
                    color = MaterialTheme.colorScheme.primary,
                    state = pullToRefreshState
                )
            },
            contentAlignment = Alignment.Center
        ) {
            Content(
                dataState = dataState,
                loadingText = loadingText,
                failureText = failureText,
                retryButtonText = retryButtonText,
                failureImageVector = failureImageVector,
                showRetryButton = showRetryButton,
                onClickRetry = onClickRetry,
                successUi = successUi
            )
        }
    } else {
        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Content(
                dataState = dataState,
                loadingText = loadingText,
                failureText = failureText,
                retryButtonText = retryButtonText,
                failureImageVector = failureImageVector,
                showRetryButton = showRetryButton,
                enablePullToRefresh = false,
                onClickRetry = onClickRetry,
                successUi = successUi
            )
        }
    }
}

@Composable
inline fun <T> Content(
    dataState: DataState<T>?,
    loadingText: String,
    failureText: String,
    retryButtonText: String,
    failureImageVector: ImageVector = defaultFailureImageVector(dataState),
    showRetryButton: Boolean = canRetryHelp(dataState),
    enablePullToRefresh: Boolean = true,
    noinline onClickRetry: () -> Unit,
    crossinline successUi: @Composable (BoxScope.(data: T) -> Unit)
) {
    when (dataState) {
        is DataState.Failure -> {
            Log.e("DataStateUi", "Error loading data", dataState.throwable)
            Column(
                modifier = Modifier
            ) {
                EmptyListHint(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacings.ScreenHorizontalSpacing)
                        .align(Alignment.CenterHorizontally),
                    hint = failureText,
                    secondaryHint = failureCause(dataState),
                    imageVector = failureImageVector
                )

                if (showRetryButton) {
                    TextButton(
                        onClick = onClickRetry,
                        content = { Text(text = retryButtonText) },
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }

        is DataState.Loading -> {
            Column(modifier = Modifier) {
                Text(
                    modifier = Modifier.fillMaxWidth(),
                    text = loadingText,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodyLarge
                )

                if (!enablePullToRefresh) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth(0.5f)
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 4.dp)
                    )
                }
            }
        }

        is DataState.Success -> {
            Box {
                successUi(dataState.data)
            }
        }

        null -> {}
    }
}

/**
 * Simply displays nothing when the data state is not loaded.
 */
@Composable
fun <T> EmptyDataStateUi(
    dataState: DataState<T>,
    otherwise: @Composable () -> Unit = {},
    content: @Composable (T) -> Unit
) {
    when (dataState) {
        is DataState.Success -> content(dataState.data)
        else -> otherwise()
    }
}

@Composable
fun <T>AnimatedDataStateUi(
    modifier: Modifier = Modifier,
    dataState: DataState<T>,
    loadingContent: @Composable () -> Unit = @Composable {
        CircularProgressIndicator()
    },
    failureContent: @Composable () -> Unit = @Composable {
        Text(text = stringResource(R.string.animated_data_state_ui_failure))
    },
    successContent: @Composable (T) -> Unit
) {
    AnimatedContent(
        targetState = dataState,
        modifier = modifier,
        label = "AnimatedDataStateUi"
    ) { state ->
        when (state) {
            is DataState.Loading -> loadingContent()
            is DataState.Failure -> failureContent()
            is DataState.Success -> successContent(state.data)
        }
    }

}