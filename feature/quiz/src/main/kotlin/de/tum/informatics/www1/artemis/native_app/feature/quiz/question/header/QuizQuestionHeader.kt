package de.tum.informatics.www1.artemis.native_app.feature.quiz.question.header

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Help
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.QuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.ExercisePointsDecimalFormat
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.ExerciseColors
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R
import de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result.LocalQuizReviewPrecision
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.formatExercisePoints
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizQuestionData
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.HelpText

private val QuizQuestionPointsDecimalFormat = ExercisePointsDecimalFormat

internal sealed interface QuizQuestionHeaderType {
    data class NoResult(
        val canDisplayQuestionHint: Boolean,
        val onRequestDisplayHint: () -> Unit,
    ) : QuizQuestionHeaderType

    data class Result(
        val achievedPoints: Double?,
        val hint: String?,
        val invalid: Boolean = false,
    ) : QuizQuestionHeaderType
}

/**
 * Helper method to fill in values from a question directly.
 */
@Composable
internal fun QuizQuestionHeader(
    modifier: Modifier,
    question: QuizQuestion,
    questionIndex: Int,
    type: QuizQuestionHeaderType
) {
    QuizQuestionHeader(
        modifier = modifier,
        questionIndex = questionIndex,
        title = question.title.orEmpty(),
        points = question.points,
        type = type,
    )
}

@Composable
internal fun QuizQuestionHeader(
    modifier: Modifier,
    questionIndex: Int,
    title: String,
    points: Double? = 1.0,
    type: QuizQuestionHeaderType
) {
    Column(modifier = modifier) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = stringResource(
                    id = R.string.quiz_participation_question_header_title,
                    questionIndex + 1,
                    title
                ),
                style = MaterialTheme.typography.titleLarge
            )

            if (type is QuizQuestionHeaderType.NoResult) {
                if (type.canDisplayQuestionHint) {
                    Button(onClick = type.onRequestDisplayHint) {
                        Icon(imageVector = Icons.Default.Help, contentDescription = null)

                        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))

                        Text(text = stringResource(id = R.string.quiz_participation_question_header_hint_button))
                    }
                } else {
                    Box(modifier = Modifier.height(ButtonDefaults.MinHeight))
                }
            }

            ScoreInfo(modifier = Modifier, type = type, points = points)
        }
    }

    if (type is QuizQuestionHeaderType.Result && type.hint != null) {
        HelpText(modifier = Modifier.fillMaxWidth(), help = type.hint)
    }
}

@Composable
private fun ScoreInfo(
    modifier: Modifier,
    points: Double?,
    type: QuizQuestionHeaderType
) {
    if (points == null || !points.isFinite()) return
    val pointsDescription = if (type is QuizQuestionHeaderType.NoResult) {
        stringResource(
            id = R.string.quiz_participation_question_header_points_description,
            QuizQuestionPointsDecimalFormat.format(points)
        )
    } else {
        null
    }
    val (scoreText, scoreTextColor) = when (type) {
        is QuizQuestionHeaderType.NoResult -> {
            stringResource(
                id = R.string.quiz_participation_question_header_points,
                QuizQuestionPointsDecimalFormat.format(points)
            ) to LocalTextStyle.current.color
        }
        is QuizQuestionHeaderType.Result -> {
            val precision = LocalQuizReviewPrecision.current
            val maxPointsFormatted = remember(points, precision) {
                formatExercisePoints(points, precision)
            }

            val achievedPointsFormatted = remember(type.achievedPoints, precision) {
                type.achievedPoints?.let { formatExercisePoints(it, precision) } ?: "–"
            }

            val isCorrect = type.achievedPoints == points

            (if (type.invalid) stringResource(R.string.quiz_review_invalid) else stringResource(
                id = R.string.quiz_result_question_header_points,
                achievedPointsFormatted,
                maxPointsFormatted
            )) to if (type.invalid || type.achievedPoints == null) LocalTextStyle.current.color else if (isCorrect) ExerciseColors.Result.success else ExerciseColors.Result.medium
        }
    }

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            modifier = Modifier.semantics {
                pointsDescription?.let { contentDescription = it }
            },
            text = scoreText,
            color = scoreTextColor,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )

        // TODO: Wait for https://github.com/ls1intum/Artemis/issues/6139
//        if (type is QuizQuestionHeaderType.Result) {
//            IconButton(onClick = { displayGradingInfo = true }) {
//                Icon(imageVector = Icons.Default.QuestionMark, contentDescription = null)
//            }
//        }
    }
}

internal fun <T : QuizQuestion> QuizQuestionData<T>.toQuizQuestionHeaderType(
    onRequestDisplayHint: () -> Unit
): QuizQuestionHeaderType =
    if (this is QuizQuestionData.ResultData) {
        QuizQuestionHeaderType.Result(
            achievedPoints = achievedPoints,
            hint = question.hint,
            invalid = question.invalid,
        )
    } else QuizQuestionHeaderType.NoResult(
        canDisplayQuestionHint = question.hint != null,
        onRequestDisplayHint = onRequestDisplayHint
    )

@Preview
@Composable
private fun QuizQuestionHeaderPreview() {
    Surface {
        QuizQuestionHeader(
            modifier = Modifier.fillMaxWidth(),
            questionIndex = 0,
            title = "My multiple choice question",
            points = 1.0,
            type = QuizQuestionHeaderType.NoResult(
                canDisplayQuestionHint = true,
                onRequestDisplayHint = {}
            )
        )
    }
}

@Preview
@Composable
private fun QuizQuestionHeaderPreviewMultiline() {
    Surface {
        QuizQuestionHeader(
            modifier = Modifier.fillMaxWidth(),
            questionIndex = 0,
            title = "My multiple choice question with a very long title that will stretch over multiple lines",
            points = 1.0,
            type = QuizQuestionHeaderType.NoResult(
                canDisplayQuestionHint = true,
                onRequestDisplayHint = {}
            )
        )
    }
}