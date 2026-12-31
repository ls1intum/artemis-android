package de.tum.informatics.www1.artemis.native_app.feature.courseview

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.CourseScaffold
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h800dp")
class CourseTabLabelsTest : BaseComposeTest() {

    private val labels = listOf("Exercises", "Lectures", "Messages", "FAQ")

    @Test
    fun `the largest font size does not cut off the names of the tabs`() {
        setupUi(fontScale = 2f)

        labels.forEach { label ->
            assertFalse(layoutOf(label).isLineEllipsized(0), "$label is cut off")
        }
        assertEquals(1, labels.map { layoutOf(it).layoutInput.style.fontSize }.distinct().size)
    }

    @Test
    fun `names of the tabs that fit keep their size`() {
        setupUi(fontScale = 1f)

        labels.forEach { label ->
            assertFalse(layoutOf(label).isLineEllipsized(0), "$label is cut off")
            assertEquals(12f, layoutOf(label).layoutInput.style.fontSize.value)
        }
    }

    private fun layoutOf(label: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        composeTestRule.onNodeWithText(label, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private fun setupUi(fontScale: Float) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                CourseScaffold(
                    modifier = Modifier,
                    courseDataState = DataState.Success(Course(id = 1, title = "Course", faqEnabled = true)),
                    serverUrl = "",
                    courseId = 1,
                    isCourseTabSelected = { false },
                    searchConfiguration = CourseSearchConfiguration.DisabledSearch,
                    collapsingContentState = CollapsingContentState(),
                    updateSelectedCourseTab = {},
                    onNavigateBack = {},
                    onReloadCourse = {},
                    onNavigateNotificationSection = {},
                    content = {}
                )
            }
        }
    }
}
