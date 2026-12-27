package de.tum.informatics.www1.artemis.native_app.feature.quiz

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class QuizQuestionOrderTest {

    private val ids = (1L..20L).toList()

    private fun quiz(randomizeQuestions: Boolean, randomizeItems: Boolean) = QuizExercise(
        randomizeQuestionOrder = randomizeQuestions,
        quizQuestions = ids.map { id ->
            MultipleChoiceQuizQuestion(
                id = id,
                randomizeOrder = randomizeItems,
                answerOptions = ids.map { MultipleChoiceQuizQuestion.AnswerOption(id = it) }
            )
        }
    )

    @Test
    fun `questions are shuffled if the quiz asks for it`() {
        val questions = quiz(randomizeQuestions = true, randomizeItems = false).questionsInRandomOrder(seed = 1)

        assertNotEquals(ids, questions.map { it.id })
        assertEquals(ids, questions.map { it.id }.sorted())
    }

    @Test
    fun `the order stays the same when the quiz is loaded again`() {
        val quiz = quiz(randomizeQuestions = true, randomizeItems = true)

        assertEquals(quiz.questionsInRandomOrder(seed = 1), quiz.copy().questionsInRandomOrder(seed = 1))
    }

    @Test
    fun `nothing is shuffled if the quiz does not ask for it`() {
        val quiz = quiz(randomizeQuestions = false, randomizeItems = false)

        assertEquals(quiz.quizQuestions, quiz.questionsInRandomOrder(seed = 1))
    }

    @Test
    fun `answer options and drag items are shuffled if the question asks for it`() {
        val multipleChoice = quiz(randomizeQuestions = false, randomizeItems = true)
            .questionsInRandomOrder(seed = 1)
            .first() as MultipleChoiceQuizQuestion
        val dragAndDrop = QuizExercise(
            quizQuestions = listOf(DragAndDropQuizQuestion(id = 1, dragItems = ids.map { DragAndDropQuizQuestion.DragItem(id = it) }))
        )
            .questionsInRandomOrder(seed = 1)
            .first() as DragAndDropQuizQuestion

        assertNotEquals(ids, multipleChoice.answerOptions.map { it.id })
        assertEquals(ids, multipleChoice.answerOptions.map { it.id }.sorted())
        assertNotEquals(ids, dragAndDrop.dragItems.map { it.id })
        assertEquals(ids, dragAndDrop.dragItems.map { it.id }.sorted())
    }
}
