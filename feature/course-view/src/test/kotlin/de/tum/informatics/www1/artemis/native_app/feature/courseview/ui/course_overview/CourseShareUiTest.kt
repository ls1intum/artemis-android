package de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview

import android.app.Application
import android.content.Intent
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalWindowSizeClassProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.WindowSizeClassProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.TEST_TAG_FAQ_ARTEMIS_TOP_APP_BAR_FAKE_SEARCH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import de.tum.informatics.www1.artemis.native_app.core.ui.R as UiR

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseShareUiTest : BaseComposeTest() {

    private val serverUrl = "https://artemis.tum.de/"

    // The route's course id, different from the id of the loaded course, so that the tests pin which one is linked
    private val routeCourseId = 5L

    private val sharedCourseText = "Software Engineering\n\nhttps://artemis.tum.de/courses/5"

    private val application: Application = ApplicationProvider.getApplicationContext()

    private val shareCourseLabel: String get() = context.getString(UiR.string.share_course)

    private val course = Course(id = 1, title = "Software Engineering")

    private val search = CourseSearchConfiguration.Search("", "Search exercises", {})

    @Test
    fun `test GIVEN a phone with search WHEN tapping share THEN the course title and web link are shared`() {
        setupUi(searchConfiguration = search)

        composeTestRule.onNodeWithContentDescription(shareCourseLabel).performClick()

        assertSharedCourse()
    }

    @Test
    fun `test GIVEN a phone with search WHEN the search is open THEN the share icon is hidden`() {
        setupUi(searchConfiguration = search)
        composeTestRule.onNodeWithContentDescription(shareCourseLabel).assertExists()

        composeTestRule.onNodeWithTag(TEST_TAG_FAQ_ARTEMIS_TOP_APP_BAR_FAKE_SEARCH).performClick()

        composeTestRule.onNodeWithContentDescription(shareCourseLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN a phone without search WHEN tapping share THEN the course title and web link are shared`() {
        setupUi(searchConfiguration = CourseSearchConfiguration.DisabledSearch)

        composeTestRule.onNodeWithContentDescription(shareCourseLabel).performClick()

        assertSharedCourse()
    }

    @Test
    fun `test GIVEN a tablet WHEN tapping share THEN the course title and web link are shared`() {
        setupUi(searchConfiguration = search, isTablet = true)

        composeTestRule.onNodeWithContentDescription(shareCourseLabel).performClick()

        assertSharedCourse()
    }

    @Test
    fun `test GIVEN a course with a blank title WHEN tapping share THEN only its web link is shared`() {
        setupUi(
            searchConfiguration = CourseSearchConfiguration.DisabledSearch,
            courseDataState = DataState.Success(course.copy(title = ""))
        )

        composeTestRule.onNodeWithContentDescription(shareCourseLabel).performClick()

        assertSharedCourse(expectedText = "https://artemis.tum.de/courses/5")
    }

    @Test
    fun `test GIVEN the course is loading on a phone THEN no share icon is shown`() {
        setupUi(searchConfiguration = search, courseDataState = DataState.Loading())
        composeTestRule.onNodeWithContentDescription(shareCourseLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN the course is loading on a tablet THEN no share icon is shown`() {
        setupUi(searchConfiguration = search, courseDataState = DataState.Loading(), isTablet = true)
        composeTestRule.onNodeWithContentDescription(shareCourseLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN no server url yet THEN no share icon is shown`() {
        setupUi(searchConfiguration = CourseSearchConfiguration.DisabledSearch, serverUrl = "")
        composeTestRule.onNodeWithContentDescription(shareCourseLabel).assertDoesNotExist()
    }

    private fun setupUi(
        searchConfiguration: CourseSearchConfiguration,
        courseDataState: DataState<Course> = DataState.Success(course),
        serverUrl: String = this.serverUrl,
        isTablet: Boolean = false
    ) {
        val windowSize = if (isTablet) DpSize(1000.dp, 900.dp) else DpSize(400.dp, 800.dp)
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalWindowSizeClassProvider provides object : WindowSizeClassProvider {
                    @Composable
                    override fun provideWindowSizeClass() = WindowSizeClass.calculateFromSize(windowSize)
                }
            ) {
                CourseScaffold(
                    courseDataState = courseDataState,
                    serverUrl = serverUrl,
                    courseId = routeCourseId,
                    isCourseTabSelected = { false },
                    updateSelectedCourseTab = {},
                    onNavigateBack = {},
                    onReloadCourse = {},
                    content = {},
                    searchConfiguration = searchConfiguration,
                    collapsingContentState = CollapsingContentState(),
                    onNavigateNotificationSection = {}
                )
            }
        }
    }

    private fun assertSharedCourse(expectedText: String = sharedCourseText) {
        composeTestRule.waitForIdle()
        val chooser = shadowOf(application).nextStartedActivity
        assertNotNull("No activity was started", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val sharedIntent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, sharedIntent.action)
        assertEquals(expectedText, sharedIntent.getStringExtra(Intent.EXTRA_TEXT))
        assertFalse(sharedIntent.hasExtra(Intent.EXTRA_SUBJECT))
    }
}
