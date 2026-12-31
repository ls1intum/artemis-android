package de.tum.informatics.www1.artemis.native_app.feature.quiz.screens

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.quiz.DragAndDropSubmittedAnswer
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizQuestionData
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h2000dp")
class QuizEndedScreenTest : BaseComposeTest() {

    private val submittedTitle get() = context.getString(R.string.quiz_participation_quiz_ended_submitted_title)
    private val timeOverTitle get() = context.getString(R.string.quiz_participation_quiz_ended_time_over_title)
    private val notSaved get() = context.getString(R.string.quiz_participation_quiz_ended_not_saved)

    private var hasEdited = false

    // Like in a practice quiz, the questions contain the solutions
    private val multipleChoice = QuizQuestionData.MultipleChoiceData.Editable(
        question = MultipleChoiceQuizQuestion(
            id = 1,
            title = "Choice",
            explanation = "Secret explanation",
            points = 1.0,
            singleChoice = true,
            answerOptions = listOf(
                MultipleChoiceQuizQuestion.AnswerOption(id = 11, text = "Chosen", isCorrect = false, explanation = "Secret reason", hint = "Open hint"),
                MultipleChoiceQuizQuestion.AnswerOption(id = 12, text = "Other", isCorrect = true)
            )
        ),
        optionSelectionMapping = mapOf(11L to true),
        onRequestChangeAnswerOptionSelectionState = { _, _ -> hasEdited = true }
    )

    private val spot = ShortAnswerQuizQuestion.ShortAnswerSpot(id = 21, spotNr = 1)
    private val solution = ShortAnswerQuizQuestion.ShortAnswerSolution(id = 22, text = "Secret word")

    private val shortAnswer = QuizQuestionData.ShortAnswerData.Editable(
        question = ShortAnswerQuizQuestion(
            id = 2,
            title = "Blank",
            text = "It is [-spot 1]",
            points = 1.0,
            spots = listOf(spot),
            solutions = listOf(solution),
            correctMappings = listOf(ShortAnswerQuizQuestion.ShortAnswerMapping(solution = solution, spot = spot))
        ),
        solutionTexts = mapOf(1 to "my word"),
        onUpdateSolutionText = { _, _ -> hasEdited = true }
    )

    private val location = DragAndDropQuizQuestion.DropLocation(id = 31, posX = 10.0, posY = 20.0, width = 40.0, height = 20.0)
    private val item = DragAndDropQuizQuestion.DragItem(id = 32, text = "My item")

    private val dragAndDrop = QuizQuestionData.DragAndDropData.Editable(
        question = DragAndDropQuizQuestion(
            id = 3,
            title = "Drag",
            points = 1.0,
            backgroundFilePath = "background.png",
            dropLocations = listOf(location),
            dragItems = listOf(item),
            correctMappings = listOf(DragAndDropSubmittedAnswer.DragAndDropMapping(dragItem = item, dropLocation = location))
        ),
        availableDragItems = listOf(item),
        dropLocationMapping = emptyMap(),
        onDragItemIntoDropLocation = { _, _ -> hasEdited = true },
        onSwapDropLocations = { _, _ -> hasEdited = true },
        onClearDropLocation = { hasEdited = true }
    )

    private val questions: List<QuizQuestionData<*>> = listOf(multipleChoice, shortAnswer, dragAndDrop)

    @Test
    fun `the answers stay readable after submitting but cannot be changed`() {
        setupUi(hasSubmitted = true)

        composeTestRule.onNodeWithText(submittedTitle).assertIsDisplayed()
        composeTestRule.onNodeWithText(timeOverTitle).assertDoesNotExist()
        composeTestRule.onNode(isSelectable() and isSelected()).assertExists().assertIsNotEnabled()
        composeTestRule.onAllNodes(isSelectable() and isEnabled()).assertCountEquals(0)
        composeTestRule.onNodeWithText("my word").assertIsNotEnabled()
        composeTestRule.onNodeWithText("My item").assertExists()

        composeTestRule.onNodeWithText("Other").performClick()
        assertEquals(false, hasEdited)
    }

    @Test
    fun `neither solutions nor points are shown although the questions contain them`() {
        setupUi(hasSubmitted = true)

        listOf(
            R.string.quiz_result_mc_correct,
            R.string.quiz_result_mc_wrong,
            R.string.quiz_result_sa_show_sample_solution,
            R.string.quiz_result_dnd_show_sample_solution
        ).forEach { composeTestRule.onNodeWithText(context.getString(it)).assertDoesNotExist() }
        composeTestRule.onAllNodes(hasText("Secret", substring = true)).assertCountEquals(0)
        composeTestRule
            .onAllNodes(hasText(context.getString(R.string.quiz_result_question_header_points, "–", "1")))
            .assertCountEquals(questions.size)
    }

    @Test
    fun `the hints of answer options stay readable`() {
        setupUi(hasSubmitted = true)

        composeTestRule.onNodeWithText("Open hint", substring = true).assertExists()
    }

    @Test
    fun `the overview marks the answered questions`() {
        setupUi(hasSubmitted = true)

        composeTestRule
            .onAllNodesWithContentDescription(context.getString(R.string.quiz_participation_question_answered))
            .assertCountEquals(2)
    }

    @Test
    fun `the notice says that the time is over and that changes are not saved`() {
        setupUi(hasSubmitted = false, hasSavingFailed = true)

        composeTestRule.onNodeWithText(timeOverTitle).assertIsDisplayed()
        composeTestRule.onNodeWithText(submittedTitle).assertDoesNotExist()
        composeTestRule.onNodeWithText(notSaved).assertIsDisplayed()
    }

    @Test
    fun `a save that failed before submitting is not mentioned`() {
        setupUi(hasSubmitted = true, hasSavingFailed = true)

        composeTestRule.onNodeWithText(notSaved).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w411dp-h470dp")
    fun `the questions can still be reached from the overview`() {
        setupUi(hasSubmitted = true)
        composeTestRule.onNodeWithText("3) Drag").assertDoesNotExist()

        composeTestRule
            .onNodeWithText(context.getString(R.string.quiz_participation_drag_and_drop_short))
            .performClick()

        composeTestRule.onNodeWithText("3) Drag").assertIsDisplayed()
    }

    @Test
    fun `without questions only the notice is shown`() {
        var hasLeft = false
        setupUi(hasSubmitted = true, questions = emptyList(), onLeave = { hasLeft = true })

        composeTestRule.onNodeWithText(submittedTitle).assertIsDisplayed()
        composeTestRule.onNodeWithText(context.getString(R.string.quiz_participation_quiz_ended_leave_button)).performClick()
        assertEquals(true, hasLeft)
    }

    private fun setupUi(
        hasSubmitted: Boolean,
        hasSavingFailed: Boolean = false,
        questions: List<QuizQuestionData<*>> = this.questions,
        onLeave: () -> Unit = {}
    ) {
        ArtemisImageProviderStub.setup(context)
        composeTestRule.setContent {
            CompositionLocalProvider(LocalArtemisImageProvider provides ArtemisImageProviderStub()) {
                QuizEndedScreen(
                    modifier = Modifier.fillMaxSize(),
                    type = QuizEndedScreenType.Live(onRequestLeave = onLeave),
                    hasSubmitted = hasSubmitted,
                    hasSavingFailed = hasSavingFailed,
                    questionsWithData = questions
                )
            }
        }
    }
}
