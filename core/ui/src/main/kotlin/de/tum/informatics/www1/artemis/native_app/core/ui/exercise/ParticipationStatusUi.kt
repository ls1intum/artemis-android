package de.tum.informatics.www1.artemis.native_app.core.ui.exercise

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.isUninitialized
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.notStarted
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation.InitializationState
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.studentDueDate
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.date.hasPassed

private enum class TextLength {
    Full, Short
}

/**
 * Display the participation status in a human readable form.
 * The status is displayed a a row.
 */
@Composable
fun ParticipationStatusUi(
    modifier: Modifier,
    exercise: Exercise,
    showLargeIcon: Boolean = false,
    isChip: Boolean = false
) {
    // The Android app used to show ungraded results, but this been changed in https://github.com/ls1intum/artemis-android/pull/295.
    // This flag allows to show ungraded results again if needed. Make sure to also check LocalTemplateStatus.kt and occurrences of
    // Exercise.getSpecificStudentParticipation(showUngradedResults) across the app when changing this flag.
    val showUngradedResults = false

    val participation =
        remember(exercise) { exercise.getSpecificStudentParticipation(showUngradedResults) }

    val length = if (isChip) TextLength.Short else TextLength.Full
    val textStyle =  if (isChip)  MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        else MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.secondary)


    if (participation != null && shouldShowResult(exercise, participation)) {
        // Display dynamic updates component
        ExerciseResult(
            modifier = modifier,
            showUngradedResults = showUngradedResults,
            exercise = exercise,
            showLargeIcon = showLargeIcon,
        )
    } else {
        // Simply display text
        val text = getSubmissionResultStatusText(
            participation = participation,
            exercise = exercise,
            length = length
        )

        Text(
            modifier = modifier,
            text = text,
            style = textStyle
        )
    }
}

private val Participation.hasResults: Boolean
    get() = results.orEmpty().isNotEmpty() || submissions.orEmpty().any { it.results.orEmpty().isNotEmpty() }

/**
 * Whether the status is described by a result or the state of the submission, and not by the state of the participation.
 * See submission-result-status.component.ts of the web client.
 */
@Composable
private fun shouldShowResult(exercise: Exercise, participation: Participation): Boolean = when (exercise) {
    is QuizExercise -> participation.hasResults
    is ProgrammingExercise -> participation.hasResults || !isNotSubmitted(exercise, participation)
    // The overview of the course omits the submission until its result is published.
    else -> participation.initializationState == InitializationState.FINISHED &&
            participation.submissions.orEmpty().isNotEmpty()
}

@Composable
private fun isNotSubmitted(exercise: Exercise, participation: Participation): Boolean {
    val isAfterDueDate = exercise.studentDueDate?.hasPassed() ?: false

    return isAfterDueDate && when (exercise) {
        is QuizExercise -> false
        is ProgrammingExercise -> participation.submissions.orEmpty().isEmpty()
        // Only submitting finishes the participation.
        else -> participation.initializationState != InitializationState.FINISHED &&
                participation.submissions.orEmpty().none { it.submitted == true }
    }
}

//From: https://github.com/ls1intum/Artemis/blob/5c13e2e1b5b6d81594b9123946f040cbf6f0cfc6/src/main/webapp/app/overview/submission-result-status.component.html
@Composable
private fun getSubmissionResultStatusText(
    participation: Participation?,
    exercise: Exercise,
    length: TextLength
): String {
    val isAfterDueDate = exercise.studentDueDate?.hasPassed() ?: false
    val exerciseMissedDeadline = isAfterDueDate && participation == null

    val uninitialized =
        if (exercise is QuizExercise) exercise.isUninitializedC else !isAfterDueDate && participation == null

    val notSubmitted = participation != null && isNotSubmitted(exercise, participation)

    val isStartedQuiz =
        exercise is QuizExercise && participation?.initializationState == InitializationState.INITIALIZED
    val batches = (exercise as? QuizExercise)?.quizBatches.orEmpty()
    val isBatchStarted = batches.any { it.started == true }

    val id = when {
        exercise.teamMode && exercise.studentAssignedTeamIdComputed && exercise.studentAssignedTeamId == null -> when (length) {
            TextLength.Full -> R.string.exercise_user_not_assigned_to_team
            TextLength.Short -> R.string.exercise_user_not_assigned_to_team_short
        }

        uninitialized -> when (length) {
            TextLength.Full -> R.string.exercise_user_not_started_exercise
            TextLength.Short -> R.string.exercise_not_yet_started
        }

        exerciseMissedDeadline -> when (length) {
            TextLength.Full -> R.string.exercise_exercise_missed_deadline
            TextLength.Short -> R.string.exercise_exercise_missed_deadline_short
        }

        notSubmitted -> when (length) {
            TextLength.Full -> R.string.exercise_exercise_not_submitted
            TextLength.Short -> R.string.exercise_status_dash
        }

        participation?.initializationState == InitializationState.FINISHED ||
                (isStartedQuiz && participation?.submissions.orEmpty().any { it.submitted == true }) -> when (length) {
            TextLength.Full -> R.string.exercise_user_submitted
            TextLength.Short -> R.string.exercise_user_submitted_short
        }

        isStartedQuiz && !isBatchStarted && isAfterDueDate -> when (length) {
            TextLength.Full -> R.string.exercise_exercise_missed_deadline
            TextLength.Short -> R.string.exercise_exercise_missed_deadline_short
        }

        // The overview of the course does not contain the batches.
        isStartedQuiz && (isBatchStarted || batches.isEmpty()) -> when (length) {
            TextLength.Full -> R.string.exercise_user_participating
            TextLength.Short -> R.string.exercise_user_participating_short
        }

        isStartedQuiz || exercise is QuizExercise && exercise.notStartedC -> when (length) {
            TextLength.Full -> R.string.exercise_quiz_not_started
            TextLength.Short -> R.string.exercise_not_yet_started
        }

        else -> R.string.exercise_status_dash
    }

    return stringResource(id = id)
}

val QuizExercise.isUninitializedC: Boolean
    @Composable get() = isUninitialized.collectAsState(initial = false).value

val QuizExercise.notStartedC: Boolean
    @Composable get() = notStarted.collectAsState(initial = false).value