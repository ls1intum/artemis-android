package de.tum.informatics.www1.artemis.native_app.feature.courseview.ui

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseExerciseService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseAvailableTabs
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseViewModelSearchTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `spaces around the query are ignored`() = runTest(dispatcher) {
        val course = Course(
            exercises = listOf(TextExercise(id = 1, title = "Sorting"), TextExercise(id = 2, title = "Graphs")),
            lectures = listOf(Lecture(id = 3, title = "Sorting"), Lecture(id = 4, title = "Graphs"))
        )
        val viewModel = viewModel(course)

        viewModel.onUpdateExerciseQuery(" sorting ")
        viewModel.onUpdateLectureQuery(" graphs ")

        val exercises = viewModel.exercisesTimeFrame.filterSuccess().first()
        val lectures = viewModel.lecturesTimeFrame.filterSuccess().first()
        assertEquals(listOf(1L), exercises.flatMap { it.items }.map { it.id })
        assertEquals(listOf(4L), lectures.flatMap { it.items }.map { it.id })
    }

    private fun viewModel(course: Course) = CourseViewModel(
        courseId = 1L,
        courseService = object : CourseService {
            override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> =
                flowOf(ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student"))

            override suspend fun getAvailableTabs(courseId: Long): NetworkResponse<CourseAvailableTabs> =
                error("Not used")

            override suspend fun getCourse(courseId: Long): NetworkResponse<Course> = NetworkResponse.Response(course)

            override suspend fun getCourseWithContent(courseId: Long): NetworkResponse<Course> =
                NetworkResponse.Response(course)
        },
        liveParticipationService = object : LiveParticipationService {
            override val personalSubmissionUpdater: Flow<Result> = emptyFlow()

            override fun getLatestPendingSubmissionByParticipationIdFlow(
                participationId: Long,
                exerciseId: Long,
                personal: Boolean,
                fetchPending: Boolean
            ): Flow<LiveParticipationService.ProgrammingSubmissionStateData?> = emptyFlow()

            override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
        },
        courseExerciseService = object : CourseExerciseService {
            override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

            override suspend fun startExercise(exerciseId: Long): NetworkResponse<Participation> = error("Not used")
        },
        networkStatusProvider = object : NetworkStatusProvider {
            override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
                flowOf(NetworkStatusProvider.NetworkStatus.Internet)
        },
        coroutineContext = dispatcher
    )
}
