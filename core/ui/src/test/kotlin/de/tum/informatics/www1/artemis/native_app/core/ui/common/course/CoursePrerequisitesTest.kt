package de.tum.informatics.www1.artemis.native_app.core.ui.common.course

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CoursePrerequisite
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CoursePrerequisitesTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the prerequisites are listed once expanded`() {
        showCourse(
            CoursePrerequisite(id = 2L, title = "Maths"),
            CoursePrerequisite(id = 1L, title = "Programming")
        )
        compose.onNodeWithText("Maths").assertDoesNotExist()

        compose.onNodeWithText("Prerequisites").performClick()

        val programming = compose.onNodeWithText("Programming").assertIsDisplayed().fetchSemanticsNode()
        val maths = compose.onNodeWithText("Maths").assertIsDisplayed().fetchSemanticsNode()
        assertTrue(programming.positionInRoot.y < maths.positionInRoot.y)

        compose.onNodeWithText("Prerequisites").performClick()
        compose.onNodeWithText("Maths").assertDoesNotExist()
    }

    @Test
    fun `a course without a prerequisite that says something has no such row`() {
        showCourse(CoursePrerequisite(id = 1L, title = " "))

        compose.onNodeWithText("Prerequisites").assertDoesNotExist()
    }

    private fun showCourse(vararg prerequisites: CoursePrerequisite) {
        compose.setContent {
            MaterialTheme {
                CourseItemPreview(
                    modifier = Modifier,
                    course = Course(id = 1L, title = "Algorithms", prerequisites = prerequisites.toList()),
                    onClick = {}
                )
            }
        }
    }
}
