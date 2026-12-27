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
import kotlinx.datetime.TimeZone
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseViewModelTimeFrameTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Clock.System.now()

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun teardown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `started lecture without an end is current for a week and past afterwards`() = runTest(dispatcher) {
        val lectures = listOf(
            Lecture(id = 1, startDate = now - 6.days),
            Lecture(id = 2, startDate = now - 8.days),
            Lecture(id = 3, startDate = now + 1.days),
            Lecture(id = 4)
        )

        val timeFrames = viewModel(Course(lectures = lectures)).lecturesTimeFrame.filterSuccess().first()

        assertEquals(
            listOf(
                "future" to listOf(3L),
                "current" to listOf(1L),
                "past" to listOf(2L),
                "noDate" to listOf(4L)
            ),
            timeFrames.map { timeFrame -> timeFrame.key to timeFrame.items.map { it.id } }
        )
    }

    @Test
    fun `week of a lecture without an end is a calendar week when the clocks change`() {
        val lecture = Lecture(id = 1, startDate = Instant.parse("2027-03-27T11:00:00Z"))

        assertEquals(
            Instant.parse("2027-04-03T10:00:00Z"),
            lecture.endDateOrOneWeekAfterStart(TimeZone.of("Europe/Berlin"))
        )
    }

    @Test
    fun `exercise is due soon in the last three days only`() = runTest(dispatcher) {
        val exercises = listOf(
            TextExercise(id = 1, dueDate = now + 3.days - 1.hours),
            TextExercise(id = 2, dueDate = now + 3.days + 1.hours)
        )

        val timeFrames = viewModel(Course(exercises = exercises)).exercisesTimeFrame.filterSuccess().first()

        assertEquals(
            listOf("dueSoon" to listOf(1L), "current" to listOf(2L)),
            timeFrames.map { timeFrame -> timeFrame.key to timeFrame.items.map { it.id } }
        )
    }

    @Test
    fun `exercises are sorted by their due date with the newest first and by title without one`() = runTest(dispatcher) {
        val exercises = listOf(
            TextExercise(id = 1, dueDate = now - 30.days),
            TextExercise(id = 2, dueDate = now - 10.days),
            TextExercise(id = 3, releaseDate = now + 1.days, dueDate = now + 5.days),
            TextExercise(id = 4, releaseDate = now + 2.days, dueDate = now + 9.days),
            TextExercise(id = 5, title = "sorting"),
            TextExercise(id = 6, title = "Arrays"),
            TextExercise(id = 7, title = "Loops", releaseDate = now - 1.days)
        )

        val timeFrames = viewModel(Course(exercises = exercises)).exercisesTimeFrame.filterSuccess().first()

        assertEquals(
            listOf(
                "future" to listOf(4L, 3L),
                "past" to listOf(2L, 1L),
                "noDate" to listOf(6L, 7L, 5L)
            ),
            timeFrames.map { timeFrame -> timeFrame.key to timeFrame.items.map { it.id } }
        )
    }

    @Test
    fun `lectures are sorted by their end or else their start with the newest first`() = runTest(dispatcher) {
        val lectures = listOf(
            Lecture(id = 1, startDate = now - 40.days),
            Lecture(id = 2, startDate = now - 50.days, endDate = now - 20.days),
            Lecture(id = 3, startDate = now - 30.days)
        )

        val timeFrames = viewModel(Course(lectures = lectures)).lecturesTimeFrame.filterSuccess().first()

        assertEquals(listOf(2L, 3L, 1L), timeFrames.single().items.map { it.id })
    }

    @Test
    fun `exercise with an individual due date is not past before that date`() = runTest(dispatcher) {
        val exercise = TextExercise(
            id = 1,
            dueDate = now - 1.days,
            studentParticipations = listOf(
                StudentParticipation.StudentParticipationImpl(testRun = false, individualDueDate = now + 4.days)
            )
        )

        val timeFrames = viewModel(Course(exercises = listOf(exercise))).exercisesTimeFrame.filterSuccess().first()

        assertEquals(listOf("current"), timeFrames.map { it.key })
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
