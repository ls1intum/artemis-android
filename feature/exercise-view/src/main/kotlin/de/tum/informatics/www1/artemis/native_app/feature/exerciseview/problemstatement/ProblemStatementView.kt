package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.R
import org.koin.androidx.compose.koinViewModel

/**
 * Shows the problem statement of the exercise in its full height, so it has to be placed in a scrollable parent.
 */
@Composable
internal fun ProblemStatementView(
    modifier: Modifier,
    exercise: Exercise
) {
    // Not the setting of the system, since the text has to be readable on the background of the app.
    val darkMode = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // From the resources and not the setting of the system, since the app is English for languages it does not support.
    val language = stringResource(R.string.exercise_view_overview_problem_statement_language)
    val problemStatement = exercise.toProblemStatement(darkMode, language)

    if (exercise is QuizExercise || problemStatement == null) {
        Text(
            text = stringResource(id = R.string.exercise_view_overview_problem_statement_not_available),
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = Spacings.ScreenHorizontalSpacing),
            color = MaterialTheme.colorScheme.secondary,
            style = MaterialTheme.typography.bodyMedium
        )
        return
    }

    val viewModel: ProblemStatementViewModel = koinViewModel(key = "problem-statement-${exercise.id}")
    LaunchedEffect(viewModel, problemStatement) {
        viewModel.show(problemStatement)
    }

    val html by viewModel.html.collectAsState()
    BasicDataStateUi(
        modifier = modifier.fillMaxWidth(),
        dataState = html,
        loadingText = stringResource(R.string.exercise_view_overview_problem_statement_loading),
        failureText = stringResource(R.string.exercise_view_overview_problem_statement_failure),
        retryButtonText = stringResource(R.string.exercise_view_overview_problem_statement_try_again),
        enablePullToRefresh = false,
        onClickRetry = viewModel::onRequestReload
    ) { loadedHtml ->
        ProblemStatementWebView(
            modifier = Modifier.fillMaxWidth(),
            html = loadedHtml
        )
    }
}
