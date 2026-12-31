package de.tum.informatics.www1.artemis.native_app.feature.quiz

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTextInput
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizQuestionData
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.ShortAnswerQuizQuestionUi
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.draganddrop.body.DragAndDropAvailableDragItemsContainer
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.draganddrop.body.DragAndDropDragItemsRowType
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.draganddrop.body.work_area.WorkAreaDropLocation
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.draganddrop.body.work_area.WorkAreaDropLocationType
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class QuizQuestionInputTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `a short answer is not longer than the server accepts`() {
        var answer = ""
        composeRule.setContent {
            ShortAnswerQuizQuestionUi(
                modifier = Modifier,
                questionIndex = 0,
                data = QuizQuestionData.ShortAnswerData.Editable(
                    question = ShortAnswerQuizQuestion(
                        text = "[-spot 1]",
                        spots = listOf(ShortAnswerQuizQuestion.ShortAnswerSpot(id = 1, spotNr = 1))
                    ),
                    solutionTexts = emptyMap(),
                    onUpdateSolutionText = { _, text -> answer = text }
                ),
                onRequestDisplayHint = {}
            )
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("a".repeat(300))

        assertEquals("a".repeat(255), answer)
    }

    private fun hasHintText(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.HintText, text)

    @Test
    fun `every blank of a short answer question is named and can be seen while it is empty`() {
        composeRule.setContent {
            ShortAnswerQuizQuestionUi(
                modifier = Modifier,
                questionIndex = 0,
                data = QuizQuestionData.ShortAnswerData.Editable(
                    question = ShortAnswerQuizQuestion(
                        text = "[-spot 1] [-spot 2]",
                        spots = listOf(
                            ShortAnswerQuizQuestion.ShortAnswerSpot(id = 1, spotNr = 1),
                            ShortAnswerQuizQuestion.ShortAnswerSpot(id = 2, spotNr = 2)
                        )
                    ),
                    solutionTexts = mapOf(2 to "Answer"),
                    onUpdateSolutionText = { _, _ -> }
                ),
                onRequestDisplayHint = {}
            )
        }

        composeRule.onNode(hasHintText("Blank 1")).assert(hasSetTextAction())
        composeRule.onNode(hasHintText("Blank 2")).assert(hasSetTextAction()).assert(hasText("Answer"))
        // It would replace the answer when a screen reader moves through the field by character or word
        composeRule.onAllNodes(hasSetTextAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
            .assertCountEquals(0)
    }

    @Test
    fun `an empty drop location is named`() {
        composeRule.setContent {
            WorkAreaDropLocation(
                modifier = Modifier,
                label = "Drop location 1",
                dragItem = null,
                pictureDescription = null,
                type = WorkAreaDropLocationType.Editable(onUpdateIsCurrentDragTarget = {}, onDragRelease = {})
            )
        }

        composeRule
            .onNodeWithContentDescription("Drop location 1")
            .assert(hasStateDescription("Empty"))
    }

    @Test
    fun `a drag item without text is named by its number`() {
        val picture = DragAndDropQuizQuestion.DragItem(id = 1, pictureFilePath = "picture.png")
        val text = DragAndDropQuizQuestion.DragItem(id = 2, text = "Text", pictureFilePath = "text.png")
        composeRule.setContent {
            CompositionLocalProvider(LocalArtemisImageProvider provides ArtemisImageProviderStub()) {
                DragAndDropAvailableDragItemsContainer(
                    modifier = Modifier,
                    question = DragAndDropQuizQuestion(dragItems = listOf(text, picture)),
                    dragItems = listOf(text, picture),
                    type = DragAndDropDragItemsRowType.Editable(onDragRelease = {})
                )
            }
        }

        composeRule.onNodeWithContentDescription("Image item 2").assertExists()
        composeRule.onAllNodesWithContentDescription("Image item 1").assertCountEquals(0)
    }
}
