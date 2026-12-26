package de.tum.informatics.www1.artemis.native_app.feature.iris.ask

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.ui.alert.TextAlertDialog
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.irisContext
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * Leads to the chat with Iris about a lecture. Not shown if the course does not have Iris.
 */
@Composable
fun AskIrisButton(modifier: Modifier = Modifier, courseId: Long?, lecture: Lecture) {
    AskIrisButton(modifier, courseId, lecture.id?.let { IrisContext(IrisChatMode.Lecture, it, lecture.title) })
}

/**
 * Leads to the chat with Iris about an exercise. Not shown if the course does not have Iris or if Iris cannot help with
 * this type of exercise.
 */
@Composable
fun AskIrisButton(modifier: Modifier = Modifier, exercise: Exercise) {
    AskIrisButton(modifier, exercise.course?.id, exercise.irisContext)
}

@Composable
private fun AskIrisButton(modifier: Modifier, courseId: Long?, context: IrisContext?) {
    val navigation = LocalIrisNavigation.current
    if (navigation == null || courseId == null || context == null) return

    val viewModel = koinViewModel<AskIrisViewModel>(key = "askIris|${context.mode}|${context.entityId}") {
        parametersOf(courseId, context)
    }
    val state by viewModel.state.collectAsState()
    val currentContext by rememberUpdatedState(context)

    LaunchedEffect(viewModel, navigation) {
        viewModel.events.collect { event ->
            when (event) {
                AskIrisEvent.OpenIrisTab -> navigation.openIrisTab(courseId)
                is AskIrisEvent.OpenChat -> navigation.openChat(courseId, event.sessionId, currentContext)
            }
        }
    }

    if (!state.isAvailable) return
    FilledTonalButton(
        modifier = modifier.fillMaxWidth(),
        onClick = viewModel::ask,
        enabled = !state.isOpening
    ) {
        if (state.isOpening) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(modifier = Modifier.size(18.dp), imageVector = Icons.Default.Visibility, contentDescription = null)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(stringResource(R.string.iris_ask))
    }

    if (state.hasFailed) {
        TextAlertDialog(
            title = null,
            text = stringResource(R.string.iris_ask_failed),
            confirmButtonText = stringResource(android.R.string.ok),
            dismissButtonText = null,
            onPressPositiveButton = viewModel::dismissFailure,
            onDismissRequest = viewModel::dismissFailure
        )
    }
}
