package de.tum.informatics.www1.artemis.native_app.feature.quiz.screens.work

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.quiz.QuizType
import de.tum.informatics.www1.artemis.native_app.feature.quiz.R
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizQuestionData
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.time.Clock

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class WorkOnQuizQuestionsScreenTest : BaseComposeTest() {

    private val alpha = DragAndDropQuizQuestion.DragItem(id = 501, text = "Alpha")
    private val beta = DragAndDropQuizQuestion.DragItem(id = 502, text = "Beta")
    private val first = DragAndDropQuizQuestion.DropLocation(id = 91, posX = 10.0, posY = 20.0, width = 40.0, height = 20.0)
    private val second = DragAndDropQuizQuestion.DropLocation(id = 92, posX = 50.0, posY = 180.0, width = 40.0, height = 20.0)

    private val dragAndDropQuestion = DragAndDropQuizQuestion(
        id = 8,
        backgroundFilePath = "background.png",
        dragItems = listOf(alpha, beta),
        dropLocations = listOf(first, second)
    )

    private var placed by mutableStateOf(emptyMap<Long, Long>())

    /** Every state of the answer, each of them can be saved. */
    private val placements = mutableListOf<Map<Long, Long>>()

    private fun place(placement: Map<Long, Long>) {
        placed = placement
        placements += placement
    }

    private val answeredText get() = context.getString(R.string.quiz_participation_question_answered)

    @Test
    fun `drag items are placed, moved and removed without dragging`() {
        setupUi { listOf(dragAndDropData()) }

        choose(target = "Target 1: Empty", option = "Alpha")
        assertEquals(mapOf(first.id to alpha.id), placed)

        choose(target = "Target 2: Empty", option = "Alpha")
        assertEquals(mapOf(second.id to alpha.id), placed)

        choose(target = "Target 2: Alpha", option = "Beta")
        assertEquals(mapOf(second.id to beta.id), placed)

        choose(target = "Target 2: Beta", option = "Leave empty")
        assertEquals(emptyMap(), placed)
    }

    @Test
    fun `the hint names both ways and a tap on an item leads to the list`() {
        ArtemisImageProviderStub.setup(context)
        // Low enough that the list starts below the visible part when the image is loaded.
        setupUi(height = 420.dp) { listOf(dragAndDropData()) }

        composeTestRule
            .onNodeWithText("Drag the suitable items to the correct areas, or choose them in the list below the image.")
            .assertExists()
        composeTestRule.onNodeWithText("Assign items without dragging").assertIsNotDisplayed()

        composeTestRule.onNode(hasText("Alpha") and hasClickAction()).performScrollTo().performClick()

        composeTestRule.onNodeWithText("Assign items without dragging").assertIsDisplayed()
        assertEquals(emptyMap(), placed)
    }

    @Test
    fun `an item that is moved is never without a location in between`() {
        placed = mapOf(first.id to alpha.id)
        setupUi { listOf(dragAndDropData()) }

        choose(target = "Target 2: Empty", option = "Alpha")
        choose(target = "Target 2: Alpha", option = "Alpha")

        assertEquals(listOf(mapOf(second.id to alpha.id), mapOf(second.id to alpha.id)), placements)
    }

    @Test
    fun `the whole drag and drop image can be scrolled into view at the largest text size`() {
        ArtemisImageProviderStub.setup(context)
        setupUi(fontScale = 2f) { listOf(dragAndDropData()) }

        listOf(1, 2).forEach { number ->
            composeTestRule
                .onNodeWithContentDescription(context.getString(R.string.quiz_participation_drop_location, number))
                .performScrollTo()
                .assertIsDisplayed()
        }
    }

    @Test
    fun `only answered questions are marked as answered`() {
        setupUi {
            listOf(
                multipleChoiceData(id = 1, isSelected = false),
                multipleChoiceData(id = 2, isSelected = true),
                shortAnswerData(id = 3, text = " "),
                shortAnswerData(id = 4, text = "binary search"),
                dragAndDropData()
            )
        }
        composeTestRule.onAllNodesWithContentDescription(answeredText).assertCountEquals(2)

        placed = mapOf(first.id to alpha.id)

        composeTestRule.onAllNodesWithContentDescription(answeredText).assertCountEquals(3)
    }

    private fun choose(target: String, option: String) {
        composeTestRule.onNodeWithText(target).performScrollTo().performClick()
        composeTestRule.onNode(hasText(option) and hasAnyAncestor(isPopup())).performClick()
    }

    private fun multipleChoiceData(id: Long, isSelected: Boolean) = QuizQuestionData.MultipleChoiceData.Editable(
        question = MultipleChoiceQuizQuestion(id = id),
        optionSelectionMapping = mapOf(1L to isSelected),
        onRequestChangeAnswerOptionSelectionState = { _, _ -> }
    )

    private fun shortAnswerData(id: Long, text: String) = QuizQuestionData.ShortAnswerData.Editable(
        question = ShortAnswerQuizQuestion(id = id),
        solutionTexts = mapOf(1 to text),
        onUpdateSolutionText = { _, _ -> }
    )

    private fun dragAndDropData() = QuizQuestionData.DragAndDropData.Editable(
        question = dragAndDropQuestion,
        availableDragItems = dragAndDropQuestion.dragItems.filter { it.id !in placed.values },
        dropLocationMapping = placed.entries.associate { (locationId, itemId) ->
            dragAndDropQuestion.dropLocationById.getValue(locationId) to dragAndDropQuestion.dragItemById.getValue(itemId)
        },
        onDragItemIntoDropLocation = { itemId, dropId -> place(placed.filterValues { it != itemId } + (dropId to itemId)) },
        onSwapDropLocations = { _, _ -> },
        onClearDropLocation = { dropId -> place(placed - dropId) }
    )

    private fun setupUi(fontScale: Float = 1f, height: Dp = 470.dp, questions: () -> List<QuizQuestionData<*>>) {
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalArtemisImageProvider provides ArtemisImageProviderStub(),
                LocalDensity provides Density(LocalDensity.current.density, fontScale)
            ) {
                WorkOnQuizQuestionsScreen(
                    modifier = Modifier.size(width = 320.dp, height = height),
                    quizType = QuizType.Practice,
                    questionsWithData = questions(),
                    lastSubmissionTime = null,
                    endDate = null,
                    isConnected = true,
                    overallPoints = 1.0,
                    latestSavedSubmission = null,
                    clock = Clock.System,
                    onRequestRetrySave = {}
                )
            }
        }
    }
}
