package de.tum.informatics.www1.artemis.native_app.feature.quiz.screens.work

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Done
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.QuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.ExercisePointsDecimalFormat
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.ExerciseColors
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R

@Composable
internal fun WorkOnQuizHeader(
    modifier: Modifier,
    questions: List<QuizQuestion>,
    answeredQuestionIds: Set<Long>,
    selectedQuestionIndex: Int,
    overallPoints: Double,
    onChangeSelectionQuestionIndex: (questionIndex: Int) -> Unit
) {

    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        QuizOverviewRow(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
            questions = questions,
            answeredQuestionIds = answeredQuestionIds,
            selectedQuestionIndex = selectedQuestionIndex,
            onClickQuestion = onChangeSelectionQuestionIndex
        )

        val formattedPoints = ExercisePointsDecimalFormat.format(overallPoints)
        val pointsDescription =
            stringResource(id = R.string.quiz_participation_overall_score_points_description, formattedPoints)

        Text(
            modifier = Modifier
                .padding(8.dp)
                .semantics { contentDescription = pointsDescription },
            text = stringResource(id = R.string.quiz_participation_overall_score_points, formattedPoints),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

/**
 * Row that displays all questions as circle icons. The currently selected question is highlighted.
 */
@Composable
internal fun QuizOverviewRow(
    modifier: Modifier,
    questions: List<QuizQuestion>,
    selectedQuestionIndex: Int,
    answeredQuestionIds: Set<Long> = emptySet(),
    onClickQuestion: (questionIndex: Int) -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(key1 = selectedQuestionIndex) {
        listState.animateScrollToItem(selectedQuestionIndex)
    }

    LazyRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 8.dp),
        state = listState
    ) {
        itemsIndexed(questions, key = { _, q -> q.id }) { index, question ->
            val isSelected = index == selectedQuestionIndex

            QuizQuestionRowItem(
                modifier = Modifier.size(48.dp),
                question = question,
                isSelected = isSelected,
                hasAnswer = question.id in answeredQuestionIds,
                onClick = { onClickQuestion(index) }
            )
        }
    }
}

@Composable
private fun QuizQuestionRowItem(
    modifier: Modifier,
    question: QuizQuestion,
    isSelected: Boolean,
    hasAnswer: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = when (question) {
        is DragAndDropQuizQuestion -> ExerciseColors.Quiz.Header.dragAndDrop
        is MultipleChoiceQuizQuestion -> ExerciseColors.Quiz.Header.multipleChoice
        is ShortAnswerQuizQuestion -> ExerciseColors.Quiz.Header.shortAnswer
    }

    val shortText = when (question) {
        is DragAndDropQuizQuestion -> R.string.quiz_participation_drag_and_drop_short
        is MultipleChoiceQuizQuestion -> R.string.quiz_participation_multiple_choice_short
        is ShortAnswerQuizQuestion -> R.string.quiz_participation_short_answer_short
    }

    val fullText = stringResource(
        id = when (question) {
            is DragAndDropQuizQuestion -> R.string.quiz_participation_drag_and_drop_full
            is MultipleChoiceQuizQuestion -> R.string.quiz_participation_multiple_choice_full
            is ShortAnswerQuizQuestion -> R.string.quiz_participation_short_answer_full
        }
    )

    BoxWithConstraints(
        modifier = modifier.then(
            Modifier
                .background(
                    color = backgroundColor,
                    shape = CircleShape
                )
                .let {
                    if (isSelected) {
                        it.border(
                            width = 1.dp,
                            color = ExerciseColors.Quiz.Header.selectedBorder,
                            shape = CircleShape
                        )
                    } else it
                }
                .clip(CircleShape)
                .clickable(onClick = onClick)
        )
    ) {
        val contentColor = if (isSystemInDarkTheme()) {
            Color.White
        } else {
            Color.Black
        }

        val textSize = with(LocalDensity.current) {
            maxHeight.toPx().toSp() * 0.4f
        }

        Text(
            modifier = Modifier
                .align(Alignment.Center)
                .semantics { contentDescription = fullText },
            text = stringResource(id = shortText),
            fontSize = textSize,
            color = contentColor
        )

        if (hasAnswer) {
            Icon(
                // Below the short text, which stays readable
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .size(14.dp),
                imageVector = Icons.Default.Done,
                contentDescription = stringResource(id = R.string.quiz_participation_question_answered),
                tint = contentColor
            )
        }
    }
}

private class PreviewQuestionProvider : PreviewParameterProvider<List<QuizQuestion>> {
    override val values: Sequence<List<QuizQuestion>> = sequenceOf(
        listOf(
            MultipleChoiceQuizQuestion(id = 1),
            ShortAnswerQuizQuestion(id = 2),
            DragAndDropQuizQuestion(id = 3)
        )
    )
}

@Preview
@Composable
private fun QuizHeaderPreview(
    @PreviewParameter(PreviewQuestionProvider::class) questions: List<QuizQuestion>
) {
    var selectedIndex by remember { mutableStateOf(0) }

    Surface {
        WorkOnQuizHeader(
            modifier = Modifier.fillMaxWidth(),
            questions = questions,
            answeredQuestionIds = setOf(1L),
            selectedQuestionIndex = selectedIndex,
            overallPoints = 5.0
        ) { selectedIndex = it }
    }
}

@Preview
@Composable
private fun QuizOverviewRowPreview(
    @PreviewParameter(PreviewQuestionProvider::class) questions: List<QuizQuestion>
) {
    var selectedIndex by remember { mutableStateOf(0) }

    Surface {
        QuizOverviewRow(
            modifier = Modifier.fillMaxWidth(),
            questions = questions,
            selectedQuestionIndex = selectedIndex,
            onClickQuestion = { selectedIndex = it }
        )
    }
}