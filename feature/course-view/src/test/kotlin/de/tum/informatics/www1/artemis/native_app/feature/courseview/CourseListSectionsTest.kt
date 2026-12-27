package de.tum.informatics.www1.artemis.native_app.feature.courseview

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w400dp-h1600dp")
class CourseListSectionsTest : BaseComposeTest() {
    @get:Rule
    val koin = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { NoLiveUpdates } })
    }

    private val past = Clock.System.now() - 20.days
    private val loadedCourse = DataState.Success(Course(id = 5, title = "Course"))
    private val loadedExercises = DataState.Success(
        listOf<TimeFrame<Exercise>>(
            TimeFrame.Past(listOf(TextExercise(id = 1, title = "Sorting", dueDate = past)))
        )
    )
    private val loadedLectures = DataState.Success(
        listOf<TimeFrame<Lecture>>(
            TimeFrame.Past(listOf(Lecture(id = 2, title = "Loops", startDate = past)))
        )
    )

    private var query by mutableStateOf("")
    private var course: DataState<Course> by mutableStateOf(loadedCourse)
    private var exercises: DataState<List<TimeFrame<Exercise>>> by mutableStateOf(loadedExercises)
    private var lectures: DataState<List<TimeFrame<Lecture>>> by mutableStateOf(loadedLectures)

    @Test
    fun `exercise sections stay collapsed after a search without results`() {
        show()
        collapse(EXERCISE_SECTION, "Sorting")

        searchWithoutResults()

        assertCollapsed(EXERCISE_SECTION, "Sorting")
    }

    @Test
    fun `exercise sections stay collapsed after the course was loaded again`() {
        show()
        collapse(EXERCISE_SECTION, "Sorting")

        reload(EXERCISE_SECTION)

        assertCollapsed(EXERCISE_SECTION, "Sorting")
    }

    @Test
    fun `lecture sections stay collapsed after a search without results`() {
        show()
        openLectures()
        collapse(LECTURE_SECTION, "Loops")

        searchWithoutResults()

        assertCollapsed(LECTURE_SECTION, "Loops")
    }

    @Test
    fun `lecture sections stay collapsed after the course was loaded again`() {
        show()
        openLectures()
        collapse(LECTURE_SECTION, "Loops")

        reload(LECTURE_SECTION)

        assertCollapsed(LECTURE_SECTION, "Loops")
    }

    @Test
    fun `collapsing exercises does not collapse lectures`() {
        show()
        collapse(EXERCISE_SECTION, "Sorting")

        openLectures()

        composeTestRule.onNodeWithText("Loops").assertIsDisplayed()
    }

    private fun openLectures() {
        composeTestRule.onNodeWithText(context.getString(R.string.course_ui_tab_lectures)).performClick()
    }

    private fun collapse(section: String, item: String) {
        composeTestRule.onNodeWithText(item).assertIsDisplayed()
        composeTestRule.onNodeWithText(section).performClick()
        assertCollapsed(section, item)
    }

    private fun assertCollapsed(section: String, item: String) {
        composeTestRule.onNodeWithText(section).assertIsDisplayed()
        composeTestRule.onNodeWithText(item).assertDoesNotExist()
    }

    private fun searchWithoutResults() {
        query = "Recursion"
        exercises = DataState.Success(emptyList())
        lectures = DataState.Success(emptyList())
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Recursion", substring = true).assertExists()

        query = ""
        exercises = loadedExercises
        lectures = loadedLectures
        composeTestRule.waitForIdle()
    }

    private fun reload(section: String) {
        course = DataState.Loading()
        exercises = DataState.Loading()
        lectures = DataState.Loading()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(section).assertDoesNotExist()

        course = loadedCourse
        exercises = loadedExercises
        lectures = loadedLectures
        composeTestRule.waitForIdle()
    }

    private fun show() {
        composeTestRule.setContent {
            val searchConfiguration = CourseSearchConfiguration.Search(query, "Search", {})
            CourseUiScreen(
                modifier = Modifier,
                courseId = 5,
                lectureSearchConfiguration = searchConfiguration,
                collapsingContentState = CollapsingContentState(),
                exerciseSearchConfiguration = searchConfiguration,
                courseDataState = course,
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
        const val EXERCISE_SECTION = "Past (1 Exercise)"
        const val LECTURE_SECTION = "Past (1 Lecture)"
    }
}
