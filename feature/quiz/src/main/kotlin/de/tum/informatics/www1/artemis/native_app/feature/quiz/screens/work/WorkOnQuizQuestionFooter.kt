package de.tum.informatics.www1.artemis.native_app.feature.quiz.screens.work

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.QuizSubmission
import de.tum.informatics.www1.artemis.native_app.core.ui.date.getRelativeTime
import de.tum.informatics.www1.artemis.native_app.core.ui.date.hasPassed
import de.tum.informatics.www1.artemis.native_app.feature.quiz.QuizType
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.ConnectionStatusUi
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.getFormattedRelativeToFutureTimeQuizStyle
import de.tum.informatics.www1.artemis.native_app.feature.quiz.screens.Footer
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
internal fun WorkOnQuizQuestionFooter(
    modifier: Modifier,
    quizType: QuizType.WorkableQuizType,
    lastSubmissionTime: Instant?,
    endDate: Instant?,
    isConnected: Boolean,
    latestSavedSubmission: Result<QuizSubmission>?,
    clock: Clock,
    canNavigateToPreviousQuestion: Boolean,
    canNavigateToNextQuestion: Boolean,
    onRequestPreviousQuestion: () -> Unit,
    onRequestNextQuestion: () -> Unit,
    onRequestRetrySave: () -> Unit
) {
    val isPreview = LocalInspectionMode.current

    var displayButtonText by remember { mutableStateOf(!isPreview) }
    val onTextLayout = { result: TextLayoutResult ->
        if (result.hasVisualOverflow) displayButtonText = false
    }

    val previousText = stringResource(id = R.string.quiz_participation_button_previous_question)
    val nextText = stringResource(id = R.string.quiz_participation_button_next_question)

    val buttonModifier = if (displayButtonText) Modifier.fillMaxWidth() else Modifier

    if (!isConnected) {
        Box(modifier = Modifier.fillMaxWidth()) {
            ConnectionStatusUi(
                modifier = Modifier
                    .padding(8.dp)
                    .align(Alignment.Center),
                isConnected = false
            )
        }
    }

    if (latestSavedSubmission != null && latestSavedSubmission.isFailure) {
        // Display ui that the latest submission could not be uploaded
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.errorContainer)
        ) {
            Row(modifier = Modifier.padding(8.dp)) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(id = R.string.quiz_participation_save_failed),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )

                Button(onClick = onRequestRetrySave) {
                    Text(text = stringResource(id = R.string.quiz_participation_save_failed_try_again_button))
                }
            }
        }
    }

    Footer(
        modifier = modifier,
        boxTwoWeight = 0.5f,
        boxOne = {
            Button(
                onClick = onRequestPreviousQuestion,
                modifier = buttonModifier.align(Alignment.Center),
                enabled = canNavigateToPreviousQuestion
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = if (displayButtonText) null else previousText
                )

                if (displayButtonText) {
                    Text(
                        text = previousText,
                        onTextLayout = onTextLayout,
                        maxLines = 1
                    )
                }
            }
        },
        boxTwo = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (endDate != null) {
                    val isQuizDone = endDate.hasPassed(clock)
                    val relativeTime = getFormattedRelativeToFutureTimeQuizStyle(endDate, clock)

                    val text = if (isQuizDone) {
                        stringResource(id = R.string.quiz_participation_time_left_quiz_ended)
                    } else {
                        stringResource(id = R.string.quiz_participation_time_left, relativeTime)
                    }
                    Text(
                        modifier = Modifier.fillMaxWidth(),
                        text = text,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.bodyLarge
                    )
                }

                val submissionText = when(quizType) {
                    QuizType.Live -> {
                        if (lastSubmissionTime != null) {
                            val relLastSubmissionTime =
                                getRelativeTime(to = lastSubmissionTime, clock = clock, formatSeconds = true)
                            stringResource(
                                id = R.string.quiz_participation_last_saved,
                                relLastSubmissionTime
                            )
                        } else {
                            stringResource(id = R.string.quiz_participation_never_saved)
                        }
                    }
                    QuizType.Practice -> stringResource(id = R.string.quiz_participation_practice_mode)
                }

                Text(
                    text = submissionText,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        },
        boxThree = {
            Button(
                onClick = onRequestNextQuestion,
                modifier = buttonModifier.align(Alignment.Center),
                enabled = canNavigateToNextQuestion
            ) {
                if (displayButtonText) {
                    Text(
                        text = nextText,
                        onTextLayout = onTextLayout,
                        maxLines = 1
                    )
                }

                Icon(
                    imageVector = Icons.Default.ArrowForward,
                    contentDescription = if (displayButtonText) null else nextText
                )
            }
        }
    )
}