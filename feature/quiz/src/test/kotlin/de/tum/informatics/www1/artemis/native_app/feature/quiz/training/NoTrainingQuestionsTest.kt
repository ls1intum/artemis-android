package de.tum.informatics.www1.artemis.native_app.feature.quiz.training

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NoTrainingQuestionsTest : BaseComposeTest() {
    @Test
    fun `a course without questions explains itself and offers to try again or finish`() {
        val clicks = mutableListOf<String>()
        composeTestRule.setContent {
            Column {
                NoTrainingQuestions(onRetry = { clicks += "retry" }, onFinish = { clicks += "finish" })
            }
        }

        composeTestRule.onNodeWithText("No questions available").assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Training uses released quiz questions from this course. Check again later.")
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Retry").performClick()
        composeTestRule.onNodeWithText("Finish training").performClick()
        assertEquals(listOf("retry", "finish"), clicks)
    }

    @Test
    fun `the summary tells rated and practice answers apart`() {
        composeTestRule.setContent { TrainingSummaryCounts(TrainingState(answered = 10, answeredRated = 7)) }

        composeTestRule.onNodeWithText("Rated answers: 7").assertExists()
        composeTestRule.onNodeWithText("Practice answers: 3").assertExists()
    }
}
