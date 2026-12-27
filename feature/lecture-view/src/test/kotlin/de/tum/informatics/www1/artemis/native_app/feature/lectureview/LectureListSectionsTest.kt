package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrame
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.rememberTimeFrameSectionsState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1600dp")
class LectureListSectionsTest {
    @get:Rule
    val compose = createComposeRule()

    private val now = Clock.System.now()
    private var query by mutableStateOf("")
    private var lectures by mutableStateOf(
        listOf(
            TimeFrame.Past(
                listOf(
                    Lecture(id = 1, title = "Loops", startDate = now - 20.days),
                    Lecture(id = 2, title = "Arrays", startDate = now - 30.days)
                )
            ),
            TimeFrame.NoDate(listOf(Lecture(id = 3, title = "Recursion")))
        )
    )

    @Test
    fun `sections name their items and lectures without a date say so`() {
        show()

        compose.onNodeWithText("Past (2 Lectures)").assertIsDisplayed()
        compose.onNodeWithText("No date associated (1 Lecture)").assertIsDisplayed()
        compose.onNodeWithText("No date associated").assertIsDisplayed()
    }

    @Test
    fun `sections stay as the user left them when the list comes back`() {
        val tester = show()
        compose.onNodeWithText("Past (2 Lectures)").performClick()
        compose.onNodeWithText("Loops").assertDoesNotExist()

        tester.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Loops").assertDoesNotExist()
        compose.onNodeWithText("Recursion").assertIsDisplayed()
    }

    @Test
    fun `sections stay as the user left them when the course is loaded again`() {
        show()
        compose.onNodeWithText("Past (2 Lectures)").performClick()

        lectures = lectures.toList() + TimeFrame.NoDate(emptyList())
        compose.waitForIdle()

        compose.onNodeWithText("Loops").assertDoesNotExist()
    }

    @Test
    fun `a search shows matches in collapsed sections and restores them afterwards`() {
        show()
        val allLectures = lectures
        compose.onNodeWithText("Past (2 Lectures)").performClick()

        query = "Loops"
        lectures = listOf(TimeFrame.Past(allLectures.first().items.take(1)))
        compose.waitForIdle()
        compose.onNodeWithText("Loops").assertIsDisplayed()

        query = ""
        lectures = allLectures
        compose.waitForIdle()
        compose.onNodeWithText("Loops").assertDoesNotExist()
        compose.onNodeWithText("Recursion").assertIsDisplayed()
    }

    private fun show(): StateRestorationTester {
        val tester = StateRestorationTester(compose)
        tester.setContent {
            MaterialTheme {
                LectureOverviewBody(
                    modifier = Modifier.fillMaxSize(),
                    lectures = lectures,
                    collapsingContentState = CollapsingContentState(),
                    query = query,
                    sectionsState = rememberTimeFrameSectionsState(),
                    onSelectLecture = {},
                    selectedLectureId = null
                )
            }
        }
        return tester
    }
}
