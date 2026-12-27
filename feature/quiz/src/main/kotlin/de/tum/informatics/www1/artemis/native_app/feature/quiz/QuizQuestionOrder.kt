package de.tum.informatics.www1.artemis.native_app.feature.quiz

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.QuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import kotlin.random.Random

/**
 * Shuffles the questions, and the answer options and drag items within them, where the quiz asks for it, like the web app.
 * The same [seed] always leads to the same order.
 */
internal fun QuizExercise.questionsInRandomOrder(seed: Long): List<QuizQuestion> {
    val questions = quizQuestions.map { question ->
        if (question.randomizeOrder) question.withShuffledItems(Random(seed + question.id)) else question
    }

    return if (randomizeQuestionOrder == true) questions.shuffled(Random(seed)) else questions
}

private fun QuizQuestion.withShuffledItems(random: Random): QuizQuestion = when (this) {
    is MultipleChoiceQuizQuestion -> copy(answerOptions = answerOptions.shuffled(random))
    is DragAndDropQuizQuestion -> copy(dragItems = dragItems.shuffled(random))
    is ShortAnswerQuizQuestion -> this
}
