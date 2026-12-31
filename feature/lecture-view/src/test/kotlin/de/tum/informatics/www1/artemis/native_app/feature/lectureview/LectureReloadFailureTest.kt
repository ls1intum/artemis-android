package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.offsetBy
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseExerciseService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ServerTimeService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitText
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.service.LectureService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LectureReloadFailureTest {

    private val serverUrl = MutableStateFlow("https://a.example")

    @Volatile
    private var response: NetworkResponse<Lecture> = NetworkResponse.Response(Lecture(id = 7, title = "Sorting"))

    private var viewModel: LectureViewModel? = null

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
    fun `the lecture stays if it cannot be loaded again`() = runBlocking {
        val viewModel = createViewModel()

        withTimeout(5_000) {
            viewModel.lectureDataState.filterSuccess().first()

            response = NetworkResponse.Failure(RuntimeException("Server not available"))
            viewModel.onRequestReload()
            viewModel.refreshFailed.first()
        }

        assertEquals("Sorting", viewModel.lectureDataState.value.orNull()?.title)
    }

    @Test
    fun `the lecture of another server does not stay`() {
        runBlocking {
            val viewModel = createViewModel()

            withTimeout(5_000) {
                viewModel.lectureDataState.filterSuccess().first()

                response = NetworkResponse.Failure(RuntimeException("Server not available"))
                serverUrl.value = "https://b.example"
                viewModel.lectureDataState.filterIsInstance<DataState.Failure<Lecture>>().first()
            }
        }
    }

    @Test
    fun `a unit completed here and reset elsewhere is not completed after a refresh`() = runBlocking {
        response = NetworkResponse.Response(Lecture(id = 7, lectureUnits = listOf(LectureUnitText(id = 3))))
        val viewModel = createViewModel()

        withTimeout(5_000) {
            viewModel.lectureUnits.first { it.isNotEmpty() }
            viewModel.updateLectureUnitIsComplete(3, true).await()
            viewModel.lectureUnits.first { units -> units.single().completed }

            viewModel.onRequestReload()
            viewModel.lectureUnits.first { units -> !units.single().completed }
        }

        assertFalse(viewModel.lectureUnits.value.single().completed)
    }

    private fun createViewModel(): LectureViewModel {
        val loggedIn: ArtemisContext.LoggedIn =
            ArtemisContextImpl.LoggedIn("https://a.example", "token", "student")

        return LectureViewModel(
            lectureId = 7,
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            lectureService = object : LectureService {
                override suspend fun loadLecture(lectureId: Long, serverUrl: String, authToken: String) = response

                override suspend fun loadCourseLecturesWithSlides(
                    courseId: Long,
                    serverUrl: String,
                    authToken: String
                ): NetworkResponse<List<Lecture>> = error("Not used")

                override suspend fun completeLectureUnit(
                    lectureUnitId: Long,
                    lectureId: Long,
                    completed: Boolean,
                    serverUrl: String,
                    authToken: String
                ): NetworkResponse<Unit> = NetworkResponse.Response(Unit)
            },
            serverConfigurationService = object : ServerConfigurationService {
                override val serverUrl: Flow<String> = this@LectureReloadFailureTest.serverUrl

                override suspend fun updateServerUrl(serverUrl: String) = Unit
            },
            accountService = object : AccountService {
                override val authenticationData: Flow<AccountService.AuthenticationData> =
                    flowOf(AccountService.AuthenticationData.LoggedIn("token", "student"))

                override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true

                override suspend fun logout() = Unit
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
            savedStateHandle = SavedStateHandle(),
            channelService = ChannelServiceStub,
            serverTimeService = object : ServerTimeService {
                override val onArtemisContextChanged = flowOf(loggedIn)

                override fun getServerClock() = flowOf(Clock.System.offsetBy(Duration.ZERO))
            },
            courseExerciseService = object : CourseExerciseService {
                override val onArtemisContextChanged = flowOf(loggedIn)

                override suspend fun startExercise(exerciseId: Long): NetworkResponse<Participation> =
                    error("Not used")
            }
        ).also { viewModel = it }
    }
}
