package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.serialization.Serializable

@Serializable
data class CourseWithScore(
    val course: Course,
    val totalScores: TotalScores
) {
    @Serializable
    data class TotalScores(
        val maxPoints: Float,
        val reachablePoints: Float,
        val studentScores: StudentScores
    ) {
        @Serializable
        data class StudentScores(
            val absoluteScore: Float,
            val relativeScore: Float,
            val currentRelativeScore: Float,
            val presentationScore: Float
        )
    }
}

// Inspired by the Artemis iOS app
// https://github.com/ls1intum/artemis-ios/blob/c6c3aaea962539ef213ea86669ba3cb1a8bbf91f/ArtemisKit/Sources/Dashboard/CourseGridCell.swift
fun CourseWithScore.upcomingExercises(): List<Exercise> {
    return course.exercises
        .filter { exercise ->
            val dueDate = exercise.dueDate
            dueDate == null || dueDate > Clock.System.now()
        }
        // The order has to be the same as in the Artemis iOS app, so that both name the same next exercise
        .sortedWith(
            compareBy<Exercise, Instant?>(nullsLast()) { it.dueDate }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title.orEmpty() }
                .thenBy { it.id ?: 0L }
        )
}