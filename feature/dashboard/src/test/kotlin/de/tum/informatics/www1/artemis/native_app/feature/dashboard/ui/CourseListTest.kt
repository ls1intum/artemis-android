package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui

import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp")
class CourseListTest {

    @get:Rule
    val compose = createComposeRule()

    private val lastLine = "No exercise planned"

    @Test
    fun `a card has the usual height with the default font size`() {
        showCourse(Course(id = 1L, title = "Algorithms"), points = 50f, fontScale = 1f)

        compose.onNodeWithTag(testTagForCourse(1L)).assertHeightIsEqualTo(250.dp)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun `a card has the usual height on a tablet`() {
        showCourse(Course(id = 1L, title = "Algorithms"), points = 50f, fontScale = 1f)

        compose.onNodeWithTag(testTagForCourse(1L)).assertHeightIsEqualTo(250.dp)
    }

    @Test
    fun `the largest font size does not cut off the last line of a card`() {
        showCourse(Course(id = 1L, title = "Algorithms"), points = 50f, fontScale = 2f)

        val layouts = mutableListOf<TextLayoutResult>()
        val text = compose.onNodeWithText(lastLine, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            .fetchSemanticsNode()
        assertEquals(layouts.single().multiParagraph.height, text.boundsInRoot.height, 1f)
    }

    @Test
    fun `a course without title and icon is shown with a placeholder`() {
        showCourse(Course(id = 1L), points = 0f, fontScale = 1f)

        compose.onNodeWithText("Course without title", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun `the courses that were not accessed recently are listed as all courses`() {
        compose.setContent {
            MaterialTheme {
                CourseList(
                    modifier = Modifier,
                    courses = listOf(courseWithScore(Course(id = 1L, title = "Algorithms"))),
                    courseListState = rememberLazyGridState(),
                    recentCourses = listOf(courseWithScore(Course(id = 2L, title = "Databases"))),
                    onClickOnCourse = {}
                )
            }
        }

        compose.onNodeWithText("All courses").assertIsDisplayed()
    }

    private fun showCourse(course: Course, points: Float, fontScale: Float) {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                MaterialTheme {
                    CourseList(
                        modifier = Modifier,
                        courses = listOf(courseWithScore(course, points)),
                        courseListState = rememberLazyGridState(),
                        recentCourses = emptyList(),
                        onClickOnCourse = {}
                    )
                }
            }
        }
    }
}

internal fun courseWithScore(course: Course, points: Float = 0f) = CourseWithScore(
    course = course,
    totalScores = CourseWithScore.TotalScores(
        maxPoints = 100f,
        reachablePoints = 100f,
        studentScores = CourseWithScore.TotalScores.StudentScores(
            absoluteScore = points,
            relativeScore = points,
            currentRelativeScore = points,
            presentationScore = 0f
        )
    )
)
