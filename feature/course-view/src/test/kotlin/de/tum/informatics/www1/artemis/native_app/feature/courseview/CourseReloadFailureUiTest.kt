package de.tum.informatics.www1.artemis.native_app.feature.courseview

import android.os.Looper
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseExerciseService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseAvailableTabs
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.CourseViewModel
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.CourseUiScreen
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.LocalVisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.metistest.VisibleMetisContextManagerMock
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseReloadFailureUiTest : BaseComposeTest() {

    private val course = Course(id = 1, title = "Course", exercises = listOf(TextExercise(id = 2, title = "Essay")))

    private val courseWithoutExercises = course.copy(
        exercises = emptyList(),
        failedContent = setOf(Course.Content.EXERCISES)
    )

    private val failure = NetworkResponse.Failure<Course>(RuntimeException("Server not available"))

    @Volatile
    private var response: NetworkResponse<Course> = NetworkResponse.Response(course)

    private val liveParticipationService = object : LiveParticipationService {
        override val personalSubmissionUpdater: Flow<Result> = emptyFlow()

        override fun getLatestPendingSubmissionByParticipationIdFlow(
            participationId: Long,
            exerciseId: Long,
            personal: Boolean,
            fetchPending: Boolean
        ): Flow<LiveParticipationService.ProgrammingSubmissionStateData?> = emptyFlow()

        override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
    }

    @get:Rule
    val koinRule = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { liveParticipationService } })
    }

    @Test
    fun `the exercises stay if the course cannot be loaded again`() = assertExercisesStay(failure)

    @Test
    fun `the exercises stay if only they cannot be loaded again`() =
        assertExercisesStay(NetworkResponse.Response(courseWithoutExercises))

    @Test
    fun `exercises that could not be loaded are an error that can be retried`() {
        response = NetworkResponse.Response(courseWithoutExercises)
        show()

        waitForText(R.string.course_ui_loading_exercises_failed)
        // The rest of the course is still there.
        composeTestRule.onNodeWithText("Course").assertExists()
        composeTestRule.onNodeWithText(context.getString(R.string.course_ui_tab_lectures)).assertExists()

        response = NetworkResponse.Response(course)
        composeTestRule.onNodeWithText(context.getString(R.string.course_ui_loading_course_try_again)).performClick()

        composeTestRule.waitUntilExactlyOneExists(hasText("Essay"), TIMEOUT_MILLIS)
    }

    private fun assertExercisesStay(reloadResponse: NetworkResponse<Course>) {
        val viewModel = show()
        composeTestRule.waitUntilExactlyOneExists(hasText("Essay"), TIMEOUT_MILLIS)

        response = reloadResponse
        viewModel.onRequestReload()
        // Skips the pauses between the attempts.
        shadowOf(Looper.getMainLooper()).idleFor(10, TimeUnit.SECONDS)

        composeTestRule.waitUntil(TIMEOUT_MILLIS) { ShadowToast.shownToastCount() == 1 }
        assertEquals(context.getString(R.string.course_ui_refresh_failed), ShadowToast.getTextOfLatestToast())
        composeTestRule.onNodeWithText("Essay").assertExists()
    }

    private fun waitForText(id: Int) =
        composeTestRule.waitUntilExactlyOneExists(hasText(context.getString(id)), TIMEOUT_MILLIS)

    private fun show(): CourseViewModel {
        val loggedIn: ArtemisContext.LoggedIn =
            ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")

        val viewModel = CourseViewModel(
            courseId = 1,
            courseService = object : CourseService {
                override val onArtemisContextChanged = flowOf(loggedIn)

                override suspend fun getAvailableTabs(courseId: Long): NetworkResponse<CourseAvailableTabs> =
                    error("Not used")

                override suspend fun getCourse(courseId: Long) = response

                override suspend fun getCourseWithContent(courseId: Long) = response
            },
            liveParticipationService = liveParticipationService,
            courseExerciseService = object : CourseExerciseService {
                override val onArtemisContextChanged = flowOf(loggedIn)

                override suspend fun startExercise(exerciseId: Long): NetworkResponse<Participation> =
                    error("Not used")
            },
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            }
        )

        composeTestRule.setContent {
            CompositionLocalProvider(LocalVisibleMetisContextManager provides VisibleMetisContextManagerMock) {
                CourseUiScreen(
                    modifier = Modifier.fillMaxSize(),
                    viewModel = viewModel,
                    courseId = 1,
                    onNavigateToExercise = {},
                    onNavigateToExerciseResultView = {},
                    onNavigateToTextExerciseParticipation = { _, _ -> },
                    onParticipateInQuiz = { _, _ -> },
                    onClickViewQuizResults = { _, _ -> },
                    onNavigateToLecture = {},
                    onNavigateToFaq = {},
                    onOpenIrisDestination = {},
                    onNavigateToIrisChat = { _, _ -> },
                    onOpenAiExperience = {},
                    onNavigateBack = {},
                    onNavigateNotificationSection = {},
                    onNavigateToSearchResult = {}
                )
            }
        }

        return viewModel
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
