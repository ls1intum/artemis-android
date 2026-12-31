package de.tum.informatics.www1.artemis.native_app.feature.quiz.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizQuestionData
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.toLockedAnswers
import de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result.QuizResultUi

sealed interface QuizEndedScreenType {
    data class Live(val onRequestLeave: () -> Unit) : QuizEndedScreenType

    data class Practice(
        val onRequestSubmit: () -> Unit,
        val isSubmitting: Boolean
    ) : QuizEndedScreenType
}

/**
 * Shows why the quiz can no longer be changed, and the answers of the student. Neither solutions nor points are shown,
 * as only the result screen knows what the server has released.
 *
 * @param hasSubmitted null as long as it is unknown
 * @param questionsWithData empty if the server does not provide the questions anymore
 */
@Composable
internal fun QuizEndedScreen(
    modifier: Modifier,
    type: QuizEndedScreenType,
    hasSubmitted: Boolean?,
    hasSavingFailed: Boolean,
    questionsWithData: List<QuizQuestionData<*>>
) {
    if (questionsWithData.isEmpty()) {
        Box(modifier = modifier.verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
            QuizEndedNotice(
                modifier = Modifier.padding(16.dp),
                type = type,
                hasSubmitted = hasSubmitted,
                hasSavingFailed = hasSavingFailed
            )
        }
    } else {
        val lockedAnswers = remember(questionsWithData) { questionsWithData.map { it.toLockedAnswers() } }

        QuizResultUi(
            modifier = modifier.padding(top = 8.dp),
            quizQuestions = lockedAnswers.map { it.question },
            quizQuestionsWithData = lockedAnswers,
            answeredQuestionIds = lockedAnswers.filter { it.hasAnswer }.map { it.question.id }.toSet()
        ) {
            QuizEndedNotice(
                modifier = Modifier,
                type = type,
                hasSubmitted = hasSubmitted,
                hasSavingFailed = hasSavingFailed
            )
        }
    }
}

@Composable
private fun QuizEndedNotice(
    modifier: Modifier,
    type: QuizEndedScreenType,
    hasSubmitted: Boolean?,
    hasSavingFailed: Boolean
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val (text, buttonText) = when (type) {
            is QuizEndedScreenType.Live ->
                R.string.quiz_participation_quiz_ended_live_text to R.string.quiz_participation_quiz_ended_leave_button
            is QuizEndedScreenType.Practice ->
                R.string.quiz_participation_quiz_ended_practice_text to R.string.quiz_participation_quiz_ended_submit_button
        }

        if (hasSubmitted != null) {
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
                text = stringResource(
                    id = if (hasSubmitted) R.string.quiz_participation_quiz_ended_submitted_title
                    else R.string.quiz_participation_quiz_ended_time_over_title
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
        }

        Text(
            modifier = Modifier.fillMaxWidth(),
            text = stringResource(id = text),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )

        // After submitting, the server has all answers
        if (hasSavingFailed && hasSubmitted == false) {
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(id = R.string.quiz_participation_quiz_ended_not_saved),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
        }

        val isSubmitting = type is QuizEndedScreenType.Practice && type.isSubmitting

        Button(
            modifier = Modifier,
            enabled = !isSubmitting,
            onClick = when (type) {
                is QuizEndedScreenType.Live -> type.onRequestLeave
                is QuizEndedScreenType.Practice -> type.onRequestSubmit
            }
        ) {
            Text(text = stringResource(id = buttonText))
        }

        if (isSubmitting) {
            CircularProgressIndicator()
        }
    }
}
