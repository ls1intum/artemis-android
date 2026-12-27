package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import androidx.lifecycle.SavedStateHandle
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.common.ClockWithOffset
import de.tum.informatics.www1.artemis.native_app.core.common.offsetBy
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
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LectureViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private val clock = object : Clock {
        private val start = Clock.System.now()

        override fun now() = start + dispatcher.scheduler.currentTime.milliseconds
    }

    private val authenticationData =
        MutableStateFlow<AccountService.AuthenticationData>(loggedInAs("alice", token = "first"))

    private var lecture = Lecture(id = 7, title = "Sorting", lectureUnits = listOf(LectureUnitText(id = 3)))

    private var blockedLoading: CompletableDeferred<Unit>? = null

    private val usedTokens = CopyOnWriteArrayList<String>()

    private val completionRequests = CopyOnWriteArrayList<Boolean>()

    private val completionAnswers = Channel<NetworkResponse<Unit>>(Channel.UNLIMITED)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a renewed token does not load the lecture again but is used from then on`() {
        val viewModel = createViewModel()

        authenticationData.value = loggedInAs("alice", token = "second")
        assertEquals(listOf("first"), usedTokens)

        viewModel.onRequestReload()
        assertEquals(listOf("first", "second"), usedTokens)
    }

    @Test
    fun `another user loads the lecture again`() {
        createViewModel()

        authenticationData.value = loggedInAs("bob", token = "second")

        assertEquals(listOf("first", "second"), usedTokens)
    }

    @Test
    fun `a unit is completed at once and stays completed`() {
        val viewModel = createViewModel()

        val change = viewModel.updateLectureUnitIsComplete(3, true)
        assertTrue(viewModel.isUnitCompleted())

        completionAnswers.trySend(NetworkResponse.Response(Unit))
        assertTrue(change.getCompleted())
        assertTrue(viewModel.isUnitCompleted())
    }

    @Test
    fun `a unit is not completed any more if the server does not accept it`() {
        val viewModel = createViewModel()

        val change = viewModel.updateLectureUnitIsComplete(3, true)
        completionAnswers.trySend(failure())

        assertFalse(change.getCompleted())
        assertFalse(viewModel.isUnitCompleted())
    }

    @Test
    fun `quick changes end with what the server accepted`() {
        val viewModel = createViewModel()

        viewModel.updateLectureUnitIsComplete(3, true)
        viewModel.updateLectureUnitIsComplete(3, false)
        assertFalse(viewModel.isUnitCompleted())
        assertEquals(listOf(true), completionRequests)

        completionAnswers.trySend(NetworkResponse.Response(Unit))
        assertFalse(viewModel.isUnitCompleted())
        assertEquals(listOf(true, false), completionRequests)

        completionAnswers.trySend(failure())
        assertTrue(viewModel.isUnitCompleted())
    }

    @Test
    fun `the lecture is not loaded while a change is saved`() {
        val viewModel = createViewModel()

        viewModel.updateLectureUnitIsComplete(3, true)
        viewModel.onRequestReload()
        assertEquals(1, usedTokens.size)

        lecture = lecture.copy(lectureUnits = listOf(LectureUnitText(id = 3, completed = true)))
        completionAnswers.trySend(NetworkResponse.Response(Unit))
        assertEquals(2, usedTokens.size)
        assertTrue(viewModel.isUnitCompleted())
    }

    @Test
    fun `a change made while the lecture is loaded stays`() {
        val viewModel = createViewModel()
        val loading = CompletableDeferred<Unit>()
        blockedLoading = loading
        lecture = lecture.copy(title = "Sorting and searching")

        viewModel.onRequestReload()
        viewModel.updateLectureUnitIsComplete(3, true)
        loading.complete(Unit)
        assertEquals("Sorting and searching", viewModel.lectureDataState.value.orNull()?.title)
        assertTrue(viewModel.isUnitCompleted())

        completionAnswers.trySend(NetworkResponse.Response(Unit))
        assertTrue(viewModel.isUnitCompleted())
    }

    @Test
    fun `a unit appears when it is released`() {
        lecture = lecture.copy(
            lectureUnits = listOf(
                LectureUnitText(id = 3),
                LectureUnitText(id = 4, releaseDate = clock.now() + 1.hours)
            )
        )
        val viewModel = createViewModel()
        assertEquals(listOf(3L), viewModel.lectureUnits.value.map { it.id })

        dispatcher.scheduler.advanceTimeBy(2.hours)

        assertEquals(listOf(3L, 4L), viewModel.lectureUnits.value.map { it.id })
    }

    private fun LectureViewModel.isUnitCompleted(): Boolean = lectureUnits.value.single().completed

    private fun failure(): NetworkResponse<Unit> = NetworkResponse.Failure(RuntimeException("Server not available"))

    private fun loggedInAs(username: String, token: String) =
        AccountService.AuthenticationData.LoggedIn(token, username)

    private fun createViewModel(): LectureViewModel {
        val loggedIn: ArtemisContext.LoggedIn =
            ArtemisContextImpl.LoggedIn("https://a.example", "token", "student")

        return LectureViewModel(
            lectureId = 7,
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            lectureService = object : LectureService {
                override suspend fun loadLecture(
                    lectureId: Long,
                    serverUrl: String,
                    authToken: String
                ): NetworkResponse<Lecture> {
                    usedTokens += authToken
                    blockedLoading?.await()
                    return NetworkResponse.Response(lecture)
                }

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
                ): NetworkResponse<Unit> {
                    completionRequests += completed
                    return completionAnswers.receive()
                }
            },
            serverConfigurationService = object : ServerConfigurationService {
                override val serverUrl: Flow<String> = flowOf("https://a.example")

                override suspend fun updateServerUrl(serverUrl: String) = Unit
            },
            accountService = object : AccountService {
                override val authenticationData: Flow<AccountService.AuthenticationData> =
                    this@LectureViewModelTest.authenticationData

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

                override fun getServerClock(): Flow<ClockWithOffset> = flowOf(clock.offsetBy(Duration.ZERO))
            },
            courseExerciseService = object : CourseExerciseService {
                override val onArtemisContextChanged = flowOf(loggedIn)

                override suspend fun startExercise(exerciseId: Long): NetworkResponse<Participation> =
                    error("Not used")
            }
        )
    }
}
