package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise

/**
 * @param result the result whose tests decide which tasks are solved
 */
data class ProblemStatement(
    val markdown: String,
    val darkMode: Boolean,
    val result: Result?
) {
    data class Result(
        val participationId: Long,
        val resultId: Long,
        val isSuccessful: Boolean
    )
}

/** @return null if the exercise has no problem statement to show */
internal fun Exercise.toProblemStatement(darkMode: Boolean): ProblemStatement? {
    val markdown = problemStatement
    if (markdown.isNullOrBlank()) return null
    return ProblemStatement(markdown, darkMode, latestTestResult())
}

private fun Exercise.latestTestResult(): ProblemStatement.Result? {
    if (this !is ProgrammingExercise) return null
    val participation = getSpecificStudentParticipation(false)
    val participationId = participation?.id ?: return null
    val results = participation.submissions.orEmpty().flatMap { it.results.orEmpty() } + participation.results.orEmpty()

    val latestResult = results
        // AI feedback does not know any tests.
        .filter { it.assessmentType != Exercise.AssessmentType.AUTOMATIC_ATHENA }
        .filter { it.id != null }
        .maxByOrNull { it.id ?: 0L }
    val resultId = latestResult?.id ?: return null
    return ProblemStatement.Result(participationId, resultId, latestResult.successful == true)
}
