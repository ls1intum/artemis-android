package de.tum.informatics.www1.artemis.native_app.core.ui.common.course

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseItemScoreTest {
    @get:Rule
    val compose = createComposeRule()

    private var defaultTextColour = Color.Unspecified

    @Test
    fun `the progress is a whole percentage`() {
        show(points = 47f, maxPoints = 300f)

        compose.onNodeWithText("16%", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a course without points has no statistics`() {
        show(points = 0f, maxPoints = 0f)

        compose.onNodeWithText("No statistics available", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a course without achieved points names the possible ones`() {
        show(points = 0f, maxPoints = 35f)

        compose.onNodeWithText("0 / 35 Points", useUnmergedTree = true).assertExists()
    }

    @Test
    fun `the next exercise does not look like a link`() {
        show(points = 0f, maxPoints = 35f)

        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Loops", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(defaultTextColour, layouts.single().layoutInput.style.color)
    }

    @Test
    fun `the label is read together with the next exercise`() {
        show(points = 0f, maxPoints = 35f)

        compose.onNode(hasClickAction() and hasText("Loops")).assertTextEquals("Next Exercise", "Loops")
    }

    private fun show(points: Float, maxPoints: Float) {
        compose.setContent {
            MaterialTheme {
                defaultTextColour = MaterialTheme.colorScheme.onSurface
                CourseItem(
                    modifier = Modifier,
                    courseWithScore = CourseWithScore(
                        course = Course(id = 1, title = "Course", exercises = listOf(TextExercise(id = 1, title = "Loops"))),
                        totalScores = CourseWithScore.TotalScores(
                            maxPoints = maxPoints,
                            reachablePoints = maxPoints,
                            studentScores = CourseWithScore.TotalScores.StudentScores(
                                absoluteScore = points,
                                relativeScore = 0f,
                                currentRelativeScore = 0f,
                                presentationScore = 0f
                            )
                        )
                    ),
                    onClick = {}
                )
            }
        }
    }
}
