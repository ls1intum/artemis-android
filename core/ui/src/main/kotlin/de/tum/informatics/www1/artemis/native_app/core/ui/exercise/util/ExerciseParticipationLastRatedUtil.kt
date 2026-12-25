package de.tum.informatics.www1.artemis.native_app.core.ui.exercise.util

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import kotlin.time.Instant

object ExerciseParticipationLastRatedUtil {
    fun findLatestRatedResult(participation: Participation?): Result? {
        // The server sends the result inside its submission, which knows whether the build failed.
        val submissionResults = participation?.submissions.orEmpty().flatMap { submission ->
            submission.results.orEmpty().map { it.copy(submission = it.submission ?: submission) }
        }

        return (submissionResults + participation?.results.orEmpty())
            .filter { it.rated == true }
            .maxWithOrNull(compareBy<Result> { it.completionDate ?: Instant.fromEpochSeconds(0L) }.thenBy { it.id })
    }
}