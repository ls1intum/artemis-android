package de.tum.informatics.www1.artemis.native_app.feature.exercise_view

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseExerciseService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ExerciseService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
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
class ExerciseReloadFailureTest {

    @Volatile
    private var response: NetworkResponse<Exercise> = NetworkResponse.Response(TextExercise(id = 5, title = "Essay"))

    private var viewModel: ExerciseViewModel? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        // The view model continues on background threads, which must not use the main dispatcher while it is reset
        runBlocking { viewModel?.viewModelScope?.coroutineContext?.job?.cancelAndJoin() }
        Dispatchers.resetMain()
    }

    @Test
    fun `the exercise stays if it cannot be loaded again`() = runBlocking {
        val loggedIn: ArtemisContext.LoggedIn =
            ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")

        val viewModel = ExerciseViewModel(
            exerciseId = 5,
            exerciseService = object : ExerciseService {
                override val onArtemisContextChanged = flowOf(loggedIn)

                override suspend fun getExerciseDetails(exerciseId: Long) = response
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
                override val onArtemisContextChanged = flowOf(loggedIn)

                override suspend fun startExercise(exerciseId: Long): NetworkResponse<Participation> =
                    error("Not used")
            },
            channelService = ChannelServiceStub,
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            }
        )
        this@ExerciseReloadFailureTest.viewModel = viewModel

        withTimeout(5_000) {
            viewModel.exerciseDataState.filterSuccess().first()

            response = NetworkResponse.Failure(RuntimeException("Server not available"))
            viewModel.onRequestReload()
            viewModel.refreshFailed.first()
        }

        assertEquals("Essay", viewModel.exerciseDataState.value.orNull()?.title)
    }
}
