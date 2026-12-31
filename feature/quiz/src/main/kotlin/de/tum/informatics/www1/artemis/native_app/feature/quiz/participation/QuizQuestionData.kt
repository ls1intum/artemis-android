package de.tum.informatics.www1.artemis.native_app.feature.quiz.participation

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.QuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion

sealed class QuizQuestionData<T : QuizQuestion>(val question: T) {

    val hasAnswer: Boolean
        get() = when (this) {
            is ShortAnswerData -> solutionTexts.values.any { it.isNotBlank() }
            is MultipleChoiceData -> optionSelectionMapping.values.any { it }
            is DragAndDropData -> dropLocationMapping.isNotEmpty()
        }

    sealed interface EditableData

    sealed interface ResultData {
        val achievedPoints: Double?
    }

    sealed class ShortAnswerData(
        question: ShortAnswerQuizQuestion,
        val solutionTexts: Map<Int, String>,
    ) : QuizQuestionData<ShortAnswerQuizQuestion>(question) {
        class Editable(
            question: ShortAnswerQuizQuestion,
            solutionTexts: Map<Int, String>,
            val onUpdateSolutionText: (spotId: Int, newSolutionText: String) -> Unit
        ) : ShortAnswerData(question, solutionTexts), EditableData

        class Result(
            question: ShortAnswerQuizQuestion,
            solutionTexts: Map<Int, String>,
            override val achievedPoints: Double?,
            val correctness: Map<Int, Boolean?> = emptyMap(),
        ) : ShortAnswerData(question, solutionTexts), ResultData
    }

    sealed class MultipleChoiceData(
        question: MultipleChoiceQuizQuestion,
        val optionSelectionMapping: Map<Long, Boolean>,
    ) : QuizQuestionData<MultipleChoiceQuizQuestion>(question) {
        class Editable(
            question: MultipleChoiceQuizQuestion,
            optionSelectionMapping: Map<Long, Boolean>,
            val onRequestChangeAnswerOptionSelectionState: (Long, Boolean) -> Unit
        ) : MultipleChoiceData(question, optionSelectionMapping), EditableData

        class Result(
            question: MultipleChoiceQuizQuestion,
            optionSelectionMapping: Map<Long, Boolean>,
            override val achievedPoints: Double?
        ) : MultipleChoiceData(question, optionSelectionMapping), ResultData
    }

    /**
     * @property availableDragItems the items that are still freely available
     * @property dropLocationMapping holds an entry for every drop location that has a drag item placed on it
     */
    sealed class DragAndDropData(
        question: DragAndDropQuizQuestion,
        val availableDragItems: List<DragAndDropQuizQuestion.DragItem>,
        val dropLocationMapping: Map<DragAndDropQuizQuestion.DropLocation, DragAndDropQuizQuestion.DragItem>
    ) : QuizQuestionData<DragAndDropQuizQuestion>(question) {
        /**
         * @property offersChoices whether the items can also be placed without dragging at the moment
         */
        class Editable(
            question: DragAndDropQuizQuestion,
            availableDragItems: List<DragAndDropQuizQuestion.DragItem>,
            dropLocationMapping: Map<DragAndDropQuizQuestion.DropLocation, DragAndDropQuizQuestion.DragItem>,
            /** Places the item and removes it from the location it was on before, in one update. */
            val onDragItemIntoDropLocation: (itemId: Long, dropId: Long) -> Unit,
            val onSwapDropLocations: (oldDropLocationId: Long, newDropLocationId: Long) -> Unit,
            val onClearDropLocation: (dropId: Long) -> Unit,
            val offersChoices: Boolean = true
        ) : DragAndDropData(
            question, availableDragItems, dropLocationMapping
        ), EditableData

        class Result(
            question: DragAndDropQuizQuestion,
            availableDragItems: List<DragAndDropQuizQuestion.DragItem>,
            dropLocationMapping: Map<DragAndDropQuizQuestion.DropLocation, DragAndDropQuizQuestion.DragItem>,
            override val achievedPoints: Double?
        ) : DragAndDropData(
            question, availableDragItems, dropLocationMapping
        ), ResultData
    }
}

/**
 * The answers of the student, neither editable nor with anything that tells whether they are correct. The questions of
 * a practice quiz already contain the solutions while the student works on them.
 */
internal fun QuizQuestionData<*>.toLockedAnswers(): QuizQuestionData<*> = when (this) {
    is QuizQuestionData.ShortAnswerData -> QuizQuestionData.ShortAnswerData.Result(
        question = question.copy(explanation = null, solutions = emptyList(), correctMappings = null),
        solutionTexts = solutionTexts,
        achievedPoints = null
    )

    is QuizQuestionData.MultipleChoiceData -> QuizQuestionData.MultipleChoiceData.Result(
        question = question.copy(
            explanation = null,
            answerOptions = question.answerOptions.map { it.copy(isCorrect = null, explanation = null) }
        ),
        optionSelectionMapping = optionSelectionMapping,
        achievedPoints = null
    )

    is QuizQuestionData.DragAndDropData -> QuizQuestionData.DragAndDropData.Result(
        question = question.copy(explanation = null, correctMappings = null),
        availableDragItems = availableDragItems,
        dropLocationMapping = dropLocationMapping,
        achievedPoints = null
    )
}
