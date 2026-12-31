package de.tum.informatics.www1.artemis.native_app.feature.quiz.screens.work

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.DragAndDropQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.ShortAnswerQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.header.QuizQuestionHeader
import de.tum.informatics.www1.artemis.native_app.feature.quiz.question.header.QuizQuestionHeaderType
import de.tum.informatics.www1.artemis.native_app.feature.quiz.screens.work.WorkOnQuizHeader
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What a screen reader announces for the short labels.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class WorkOnQuizQuestionHeaderTest : BaseComposeTest() {

    @Test
    fun `the type of a question is read in full while the short label stays visible`() {
        setupHeader()

        composeTestRule.onNodeWithText("MC").assertContentDescriptionEquals("Multiple choice question", "Answered")
        composeTestRule.onNodeWithText("SA").assertContentDescriptionEquals("Short answer question")
        composeTestRule.onNodeWithText("DD").assertContentDescriptionEquals("Drag and drop question")
    }

    @Test
    fun `the overall points are read in full`() {
        setupHeader()

        composeTestRule.onNodeWithText("Overall: 5P").assertContentDescriptionEquals("Overall points: 5")
    }

    @Test
    fun `the points of a question are read in full`() {
        composeTestRule.setContent {
            QuizQuestionHeader(
                modifier = Modifier,
                questionIndex = 0,
                title = "Loops",
                points = 1.5,
                type = QuizQuestionHeaderType.NoResult(canDisplayQuestionHint = false, onRequestDisplayHint = {})
            )
        }

        composeTestRule.onNodeWithText("1.5P").assertContentDescriptionEquals("Points: 1.5")
    }

    private fun setupHeader() {
        composeTestRule.setContent {
            WorkOnQuizHeader(
                modifier = Modifier,
                questions = listOf(
                    MultipleChoiceQuizQuestion(id = 1),
                    ShortAnswerQuizQuestion(id = 2),
                    DragAndDropQuizQuestion(id = 3)
                ),
                answeredQuestionIds = setOf(1L),
                selectedQuestionIndex = 0,
                overallPoints = 5.0,
                onChangeSelectionQuestionIndex = {}
            )
        }
    }
}
