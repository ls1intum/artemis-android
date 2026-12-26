package de.tum.informatics.www1.artemis.native_app.core.ui.exercise.util

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import kotlin.time.Instant

/** Whether Athena has generated the result, or was asked to. */
internal val Result.isAiFeedback: Boolean
    get() = assessmentType == Exercise.AssessmentType.AUTOMATIC_ATHENA

/** Whether there is no feedback to view, because it is not generated yet or could not be generated. */
internal val Result.isAiFeedbackMissing: Boolean
    get() = isAiFeedback && successful != true

object ExerciseParticipationLastRatedUtil {
    fun findLatestRatedResult(participation: Participation?): Result? = participation.allResults()
        .filter { it.rated == true }
        .maxWithOrNull(compareBy<Result> { it.completionDate ?: Instant.fromEpochSeconds(0L) }.thenBy { it.id })

    /**
     * The result whose state the student sees. AI feedback of text and modeling exercises is not rated and has no score
     * until it exists. Its state is shown as long as no assessment or test run is rated.
     */
    fun findLatestResultToShow(participation: Participation?): Result? {
        val latestRatedResult = findLatestRatedResult(participation)
        if (latestRatedResult != null && !latestRatedResult.isAiFeedback) return latestRatedResult

        // By id as in the web client, because the completion date of requested feedback lies in the future.
        return participation.allResults()
            .filter { it.isAiFeedback }
            .maxWithOrNull(compareBy(nullsLast()) { it.id })
    }

    private fun Participation?.allResults(): List<Result> {
        // The server sends the result inside its submission, which knows whether the build failed.
        val submissionResults = this?.submissions.orEmpty().flatMap { submission ->
            submission.results.orEmpty().map { it.copy(submission = it.submission ?: submission) }
        }

        return submissionResults + this?.results.orEmpty()
    }
}