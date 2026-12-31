package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

@Category(UnitTest::class)
class UpcomingExercisesTest {

    private val now = Clock.System.now()

    @Test
    fun `many exercises with and without due date are sorted`() {
        // The sort only checks the comparator for contradictions from 32 elements on.
        val exercises = (1L..60L).map { id ->
            exercise(id, dueDate = if (id % 3 == 0L) now + (100 - id).days else null)
        }

        val upcomingExercises = courseWith(exercises).upcomingExercises()

        val withDueDate = (1L..60L).filter { it % 3 == 0L }.reversed()
        val withoutDueDate = (1L..60L).filter { it % 3 != 0L }
        assertEquals(withDueDate + withoutDueDate, upcomingExercises.map { it.id })
    }

    @Test
    fun `exercises that are already due are left out`() {
        val exercises = listOf(
            exercise(1, dueDate = null),
            exercise(2, dueDate = now - 1.days),
            exercise(3, dueDate = now + 1.days)
        )

        assertEquals(listOf(3L, 1L), courseWith(exercises).upcomingExercises().map { it.id })
    }

    @Test
    fun `exercises with the same due date are sorted by title and then by id`() {
        val dueDate = now + 1.days
        val exercises = listOf(
            exercise(5, dueDate = null, title = "Arrays"),
            exercise(4, dueDate = dueDate, title = "loops"),
            exercise(3, dueDate = dueDate, title = "Recursion"),
            exercise(2, dueDate = dueDate, title = "Loops"),
            exercise(1, dueDate = dueDate, title = "Zoo")
        )

        val upcomingExercises = courseWith(exercises).upcomingExercises()

        assertEquals(listOf(2L, 4L, 3L, 1L, 5L), upcomingExercises.map { it.id })
        assertEquals(upcomingExercises, courseWith(exercises.reversed()).upcomingExercises())
    }

    private fun exercise(id: Long, dueDate: Instant?, title: String? = null) =
        TextExercise(id = id, title = title, dueDate = dueDate)

    private fun courseWith(exercises: List<TextExercise>) = CourseWithScore(
        course = Course(id = 1, exercises = exercises),
        totalScores = CourseWithScore.TotalScores(
            maxPoints = 0f,
            reachablePoints = 0f,
            studentScores = CourseWithScore.TotalScores.StudentScores(
                absoluteScore = 0f,
                relativeScore = 0f,
                currentRelativeScore = 0f,
                presentationScore = 0f
            )
        )
    )
}
