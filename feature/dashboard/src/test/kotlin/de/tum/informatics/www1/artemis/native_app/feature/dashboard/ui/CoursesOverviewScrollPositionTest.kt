package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.BetaHintService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.SurveyHintService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class CoursesOverviewScrollPositionTest {

    @get:Rule
    val compose = createComposeRule()

    private val courses = (1L..20L).map { courseWithScore(Course(id = it, title = "Course $it")) }
    private lateinit var navController: NavHostController
    private lateinit var focusManager: FocusManager
    private lateinit var backDispatcher: OnBackPressedDispatcher
    private var query by mutableStateOf("")

    @Test
    fun `the course list keeps its position while a course is open`() {
        show()
        scrollTo(15L)

        compose.runOnUiThread { navController.navigate(COURSE) }
        compose.onNodeWithText(COURSE).assertIsDisplayed()
        compose.runOnUiThread { navController.popBackStack() }

        compose.onNodeWithTag(testTagForCourse(15L)).assertIsDisplayed()
    }

    @Test
    fun `the course list returns to its position after a search`() {
        show()
        scrollTo(15L)

        compose.onNode(hasSetTextAction()).performTextInput("Course 3")
        compose.onNodeWithTag(testTagForCourse(15L)).assertDoesNotExist()
        compose.onNode(hasSetTextAction()).performTextClearance()

        compose.onNodeWithTag(testTagForCourse(15L)).assertIsDisplayed()
    }

    @Test
    fun `the global search opens in view and keeps the position of the course list`() {
        show(isGlobalSearchAvailable = true)
        scrollTo(15L)

        compose.onNode(hasSetTextAction()).performClick()
        compose.onNodeWithText(GLOBAL_SEARCH).assertIsDisplayed()

        compose.runOnUiThread { focusManager.clearFocus() }
        compose.onNodeWithText(GLOBAL_SEARCH).assertDoesNotExist()
        compose.onNodeWithTag(testTagForCourse(15L)).assertIsDisplayed()
    }

    @Test
    fun `the global search opens in view at the top of the course list`() {
        show(isGlobalSearchAvailable = true)

        compose.onNode(hasSetTextAction()).performTextInput("Course")

        compose.onNodeWithText(GLOBAL_SEARCH).assertIsDisplayed()
    }

    @Test
    fun `back closes the global search and returns to the position of the course list`() {
        show(isGlobalSearchAvailable = true)
        scrollTo(15L)
        compose.onNode(hasSetTextAction()).performTextInput("Course 3")
        compose.onNodeWithText(GLOBAL_SEARCH).assertIsDisplayed()

        compose.runOnUiThread { backDispatcher.onBackPressed() }

        compose.onNodeWithText(GLOBAL_SEARCH).assertDoesNotExist()
        compose.onNodeWithTag(testTagForCourse(15L)).assertIsDisplayed()
    }

    private fun scrollTo(courseId: Long) {
        compose.onNodeWithTag(TEST_TAG_COURSE_LIST).performScrollToNode(hasTestTag(testTagForCourse(courseId)))
        compose.onNodeWithTag(testTagForCourse(courseId)).assertIsDisplayed()
    }

    private fun show(isGlobalSearchAvailable: Boolean = false) {
        compose.setContent {
            focusManager = LocalFocusManager.current
            backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            navController = rememberNavController()
            NavHost(navController = navController, startDestination = DASHBOARD) {
                composable(DASHBOARD) { Overview(isGlobalSearchAvailable) }
                composable(COURSE) { Text(COURSE) }
            }
        }
    }

    @Composable
    private fun Overview(isGlobalSearchAvailable: Boolean) {
        CoursesOverview(
            modifier = Modifier,
            coursesDataState = DataState.Success(
                Dashboard(courses = courses.filter { query in it.course.title }.toMutableList())
            ),
            sorting = CourseSorting.ALPHABETICAL_ASCENDING,
            query = query,
            isBeta = false,
            surveyHintService = NoSurveyHint,
            betaHintService = NoBetaHint,
            onOpenSettings = {},
            onViewCourse = {},
            onClickRegisterForCourse = {},
            onUpdateQuery = { query = it },
            onUpdateSorting = {},
            onRequestReloadDashboard = {},
            isGlobalSearchAvailable = isGlobalSearchAvailable,
            globalSearch = { modifier -> Text(GLOBAL_SEARCH, modifier) }
        )
    }

    private object NoSurveyHint : SurveyHintService {
        override val shouldShowSurveyHint: Flow<Boolean> = flowOf(false)

        override suspend fun dismissSurveyHintPermanently() = Unit
    }

    private object NoBetaHint : BetaHintService {
        override val shouldShowBetaHint: Flow<Boolean> = flowOf(false)

        override suspend fun dismissBetaHintPermanently() = Unit
    }

    private companion object {
        const val DASHBOARD = "dashboard"
        const val COURSE = "course"
        const val GLOBAL_SEARCH = "global search"
    }
}
