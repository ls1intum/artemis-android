package de.tum.informatics.www1.artemis.native_app.feature.courseview

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrame
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService.ProgrammingSubmissionStateData
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.CourseUiScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h800dp")
class CourseListScrollPositionTest : BaseComposeTest() {
    @get:Rule
    val koin = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { NoLiveUpdates } })
    }

    private val now = Clock.System.now()
    private val futureExercises = TimeFrame.Future<Exercise>(exercises("Future", 1L..1L, 60))
    private val currentExercises = TimeFrame.Current<Exercise>(exercises("Current", 11L..13L, 3))
    private val pastExercises = TimeFrame.Past<Exercise>(exercises("Past", 101L..120L, -20))
    private val futureLectures = TimeFrame.Future(lectures("Future", 1L..1L, 60))
    private val currentLectures = TimeFrame.Current(lectures("Current", 11L..13L, 0))
    private val pastLectures = TimeFrame.Past(lectures("Past", 101L..120L, -20))

    private val dueSoonExercises = TimeFrame.DueSoon<Exercise>(exercises("Due soon", 21L..21L, 1))
    private val sixExercises = exercises("Running", 31L..36L, 5)

    private lateinit var navController: NavHostController
    private var exercises: DataState<List<TimeFrame<Exercise>>> by mutableStateOf(DataState.Loading())
    private var lectures: DataState<List<TimeFrame<Lecture>>> by mutableStateOf(DataState.Loading())

    @Test
    fun `the exercise list keeps its position while an exercise is open`() {
        exercises = DataState.Success(listOf(currentExercises, pastExercises))
        show()

        assertPositionIsKept("Past exercise 15")
    }

    @Test
    fun `the exercise list with a future section keeps its position while an exercise is open`() {
        exercises = DataState.Success(listOf(futureExercises, currentExercises, pastExercises))
        show()

        assertPositionIsKept("Past exercise 15")
    }

    @Test
    fun `the lecture list keeps its position while a lecture is open`() {
        lectures = DataState.Success(listOf(currentLectures, pastLectures))
        show()
        openLectures()

        assertPositionIsKept("Past lecture 15")
    }

    @Test
    fun `the lecture list with a future section keeps its position while a lecture is open`() {
        lectures = DataState.Success(listOf(futureLectures, currentLectures, pastLectures))
        show()
        openLectures()

        assertPositionIsKept("Past lecture 15")
    }

    @Test
    fun `the list opens at the current section below one future item`() {
        exercises = DataState.Success(listOf(futureExercises, currentExercises, pastExercises))
        show()

        assertAtTop("Current (3 Exercises)")
    }

    @Test
    fun `the list opens at the current section below several future items`() {
        exercises = DataState.Success(listOf(futureWeeks(4), dueSoonExercises, TimeFrame.Current(sixExercises.take(5))))
        show()

        assertAtTop("Current (5 Exercises)")
    }

    @Test
    fun `the list opens at the current section below a future section with week headers`() {
        exercises = DataState.Success(listOf(futureWeeks(8), TimeFrame.Current(sixExercises)))
        show()

        assertAtTop("Current (6 Exercises)")
    }

    @Test
    fun `the list opens at the due soon section when there is no current section`() {
        exercises = DataState.Success(listOf(futureWeeks(8), TimeFrame.DueSoon(sixExercises)))
        show()

        assertAtTop("Due soon (6 Exercises)")
    }

    @Test
    fun `the list opens at the current section below a collapsed future section`() {
        val loaded = DataState.Success(listOf(futureWeeks(8), TimeFrame.Current(sixExercises)))
        exercises = loaded
        show()
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Future (8 Exercises)"))
        composeTestRule.onNodeWithText("Future (8 Exercises)").performClick()
        composeTestRule.onNodeWithText("Future exercise 1").assertDoesNotExist()

        exercises = DataState.Loading()
        composeTestRule.onNodeWithText("Future (8 Exercises)").assertDoesNotExist()
        exercises = loaded

        composeTestRule.onNodeWithText("Future exercise 1").assertDoesNotExist()
        assertAtTop("Current (6 Exercises)")
    }

    private fun assertAtTop(section: String) {
        val listTop = composeTestRule.onNode(hasScrollToNodeAction()).getUnclippedBoundsInRoot().top
        val sectionTop = composeTestRule.onNodeWithText(section).assertIsDisplayed().getUnclippedBoundsInRoot().top
        assertEquals(Spacings.ScreenTopBarSpacing.value, (sectionTop - listTop).value, 1f)
    }

    private fun assertPositionIsKept(item: String) {
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(item))
        composeTestRule.onNodeWithText(item).assertIsDisplayed()

        composeTestRule.runOnUiThread { navController.navigate(DETAIL) }
        composeTestRule.onNodeWithText(DETAIL).assertIsDisplayed()
        composeTestRule.onNodeWithText(item).assertDoesNotExist()
        composeTestRule.runOnUiThread { navController.popBackStack() }

        composeTestRule.onNodeWithText(item).assertIsDisplayed()
    }

    private fun openLectures() {
        composeTestRule.onNodeWithText(context.getString(R.string.course_ui_tab_lectures)).performClick()
    }

    private fun exercises(name: String, ids: LongRange, inDays: Int): List<Exercise> =
        ids.mapIndexed { index, id ->
            TextExercise(id = id, title = "$name exercise ${index + 1}", dueDate = now + inDays.days)
        }

    private fun futureWeeks(count: Int): TimeFrame<Exercise> =
        TimeFrame.Future(
            (1..count).map {
                TextExercise(id = 200L + it, title = "Future exercise $it", dueDate = now + (60 + 7 * it).days)
            }
        )

    private fun lectures(name: String, ids: LongRange, inDays: Int): List<Lecture> =
        ids.mapIndexed { index, id ->
            Lecture(id = id, title = "$name lecture ${index + 1}", startDate = now + inDays.days)
        }

    private fun show() {
        composeTestRule.setContent {
            navController = rememberNavController()
            NavHost(navController = navController, startDestination = COURSE) {
                composable(COURSE) { CourseScreen() }
                composable(DETAIL) { Text(DETAIL) }
            }
        }
    }

    @Composable
    private fun CourseScreen() {
        val searchConfiguration = CourseSearchConfiguration.Search("", "Search", {})
        CourseUiScreen(
            modifier = Modifier,
            courseId = 5,
            lectureSearchConfiguration = searchConfiguration,
            collapsingContentState = remember { CollapsingContentState() },
            exerciseSearchConfiguration = searchConfiguration,
            courseDataState = DataState.Success(Course(id = 5, title = "Course")),
            exercisesTimeFrameDataState = exercises,
            lecturesTimeFrameDataState = lectures,
            onNavigateToExercise = {},
            onNavigateToTextExerciseParticipation = { _, _ -> },
            onParticipateInQuiz = { _, _ -> },
            onNavigateToExerciseResultView = {},
            onClickViewQuizResults = { _, _ -> },
            onNavigateToLecture = {},
            onClickStartTextExercise = {},
            onNavigateToFaq = {},
            onOpenIrisDestination = {},
            onNavigateToIrisChat = { _, _ -> },
            onOpenAiExperience = {},
            onNavigateBack = {},
            onReloadCourse = {},
            onNavigateNotificationSection = {},
            onNavigateToSearchResult = {}
        )
    }

    private object NoLiveUpdates : LiveParticipationService {
        override val personalSubmissionUpdater: Flow<Result> = emptyFlow()

        override fun getLatestPendingSubmissionByParticipationIdFlow(
            participationId: Long,
            exerciseId: Long,
            personal: Boolean,
            fetchPending: Boolean
        ): Flow<ProgrammingSubmissionStateData?> = emptyFlow()

        override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
    }

    private companion object {
        const val COURSE = "course"
        const val DETAIL = "detail"
    }
}
