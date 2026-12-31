package de.tum.informatics.www1.artemis.native_app.feature.quiz.training

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import de.tum.informatics.www1.artemis.native_app.feature.quiz.screens.QuizQuestionBody
import de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result.LocalQuizReviewPrecision

/** Training shows the points with the precision of the course while preserving the shared native question body. */
@Composable
internal fun TrainingQuestionContent(
    state: TrainingState,
    session: QuizTrainingSession,
    precision: Int,
) {
    CompositionLocalProvider(LocalQuizReviewPrecision provides precision) {
        QuizQuestionBody(
            Modifier.fillMaxWidth(),
            state.answered - (if (state.evaluation != null) 1 else 0),
            state.evaluation?.let(::trainingResultData) ?: trainingEditableData(state, session),
        )
    }
}
