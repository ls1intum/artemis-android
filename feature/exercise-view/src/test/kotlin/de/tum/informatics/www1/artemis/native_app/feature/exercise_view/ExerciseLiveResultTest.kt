package de.tum.informatics.www1.artemis.native_app.feature.exercise_view

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseExerciseService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ExerciseService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.ProgrammingExerciseStudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.ProgrammingSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseLiveResultTest {

    private val context = ArtemisContextImpl.Course("https://artemis.example", "token", "student", 1)

    // Like the real service, it repeats the last result for everyone who starts to listen.
    private val liveResults = MutableSharedFlow<Result>(replay = 1)
    private var loadedResults = listOf(Result(id = 1, rated = true, score = 30f))

    private val dispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a new result is shown and stays after a refresh`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.latestResultDataState.launchIn(backgroundScope)
        assertEquals(1L, viewModel.latestResultId())

        // As the server sends it: the participation has neither submissions nor results.
        val participation = ProgrammingExerciseStudentParticipation(
            id = 3,
            testRun = false,
            exercise = ProgrammingExercise(id = 5)
        )
        liveResults.emit(Result(id = 2, rated = true, score = 80f, participation = participation))
        assertEquals(2L, viewModel.latestResultId())
        assertEquals(listOf(1L), viewModel.loadedResultIds())

        loadedResults = loadedResults + Result(id = 2, rated = true, score = 80f)
        viewModel.onRequestReload()
        advanceUntilIdle()
        assertEquals(listOf(1L, 2L), viewModel.loadedResultIds())
        assertEquals(2L, viewModel.latestResultId())
    }

    private fun ExerciseViewModel.latestResultId(): Long? =
        latestResultDataState.value.orNull()?.id

    private fun ExerciseViewModel.loadedResultIds(): List<Long?> =
        exerciseDataState.value.orNull()?.getSpecificStudentParticipation(false)
            ?.submissions.orEmpty()
            .flatMap { it.results.orEmpty() }
            .map { it.id }

    private fun createViewModel() = ExerciseViewModel(
        exerciseId = 5,
        exerciseService = object : ExerciseService {
            override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = flowOf(context)

            override suspend fun getExerciseDetails(exerciseId: Long): NetworkResponse<Exercise> {
                val participation = ProgrammingExerciseStudentParticipation(
                    id = 3,
                    testRun = false,
                    submissions = listOf(ProgrammingSubmission(id = 6, results = loadedResults))
                )
                return NetworkResponse.Response(
                    ProgrammingExercise(
                        id = exerciseId,
                        course = Course(id = 1),
                        studentParticipations = listOf(participation)
                    )
                )
            }
        },
        liveParticipationService = object : LiveParticipationService {
            override val personalSubmissionUpdater: Flow<Result> = liveResults

            override fun getLatestPendingSubmissionByParticipationIdFlow(
                participationId: Long,
                exerciseId: Long,
                personal: Boolean,
                fetchPending: Boolean
            ): Flow<LiveParticipationService.ProgrammingSubmissionStateData?> = emptyFlow()

            override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
        },
        courseExerciseService = object : CourseExerciseService {
            override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = flowOf(context)

            override suspend fun startExercise(exerciseId: Long): NetworkResponse<Participation> =
                error("Not used")
        },
        channelService = ChannelServiceStub,
        networkStatusProvider = object : NetworkStatusProvider {
            override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
        }
    )
}
