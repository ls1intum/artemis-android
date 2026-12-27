package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.ProgrammingExerciseStudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.ProgrammingSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

@Category(UnitTest::class)
class ExerciseLiveResultTest {

    private val submission = ProgrammingSubmission(id = 6, results = listOf(Result(id = 1)))
    private val exercise = ProgrammingExercise(
        id = 5,
        studentParticipations = listOf(
            ProgrammingExerciseStudentParticipation(
                id = 3,
                initializationState = Participation.InitializationState.INITIALIZED,
                testRun = false,
                submissions = listOf(submission),
                repositoryUrl = "https://artemis.example/git/repository.git"
            )
        )
    )

    @Test
    fun `a live result is added to the participation`() {
        val participation = exercise.withLiveResult(liveResult(id = 2)).participation()

        assertIs<ProgrammingExerciseStudentParticipation>(participation)
        assertEquals(listOf(2L), participation.results.orEmpty().map { it.id })
        assertEquals(listOf(submission), participation.submissions)
        assertEquals(Participation.InitializationState.INITIALIZED, participation.initializationState)
        assertEquals("https://artemis.example/git/repository.git", participation.repositoryUrl)
    }

    @Test
    fun `live results are kept until they are sent again`() {
        val results = exercise
            .withLiveResult(liveResult(id = 2, score = 10f))
            .withLiveResult(liveResult(id = 4, score = 20f))
            .withLiveResult(liveResult(id = 2, score = 30f))
            .participation().results.orEmpty()

        assertEquals(mapOf<Long?, Float?>(2L to 30f, 4L to 20f), results.associate { it.id to it.score })
        assertEquals(2, results.size)
    }

    @Test
    fun `a live result brings its participation if the exercise has none yet`() {
        val exercise = TextExercise(id = 5)
        val result = Result(
            id = 2,
            participation = StudentParticipation.StudentParticipationImpl(id = 3, testRun = false)
        )

        assertEquals(listOf(2L), exercise.withLiveResult(result).participation().results.orEmpty().map { it.id })
    }

    @Test
    fun `a result without a participation changes nothing`() {
        assertSame(exercise, exercise.withLiveResult(Result(id = 2)))
    }

    /** As the server sends it: the participation has neither submissions nor results. */
    private fun liveResult(id: Long, score: Float? = null) = Result(
        id = id,
        score = score,
        participation = ProgrammingExerciseStudentParticipation(id = 3, testRun = false)
    )

    private fun Exercise.participation(): Participation = studentParticipations.orEmpty().single()
}
