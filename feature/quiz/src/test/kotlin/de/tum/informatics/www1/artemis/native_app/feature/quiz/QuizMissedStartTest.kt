package de.tum.informatics.www1.artemis.native_app.feature.quiz

import androidx.lifecycle.SavedStateHandle
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.offsetBy
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ParticipationService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ServerTimeService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.quiz.MultipleChoiceQuizQuestion
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.QuizSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Submission
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.quiz.participation.QuizParticipationViewModel
import de.tum.informatics.www1.artemis.native_app.feature.quiz.service.QuizExerciseService
import de.tum.informatics.www1.artemis.native_app.feature.quiz.service.QuizParticipationService
import de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result.QuizReviewAttempt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import org.hildan.krossbow.stomp.StompReceipt
import org.hildan.krossbow.stomp.headers.StompSendHeaders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The connection is up the whole time. The server knows the subscription only [Server.subscriptionLatency] after the app
 * asked for it, and like Artemis it neither confirms it nor repeats what it announced before.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class QuizMissedStartTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setup() = Dispatchers.setMain(dispatcher)

    @After
    fun teardown() = Dispatchers.resetMain()

    @Test
    fun `a start announced after the subscription is active is noticed`() = runTest(dispatcher) {
        val server = Server(this, subscriptionLatency = 10.milliseconds)
        val model = server.model()
        advanceTimeBy(100.milliseconds)
        assertTrue(model.waitingForQuizStart.first())

        server.startNow()
        advanceTimeBy(1.seconds)

        assertEquals(1, server.delivered)
        assertFalse(model.waitingForQuizStart.first())
    }

    @Test
    fun `a start announced before the subscription is active is noticed`() = runTest(dispatcher) {
        val server = Server(this, subscriptionLatency = 150.milliseconds)
        val model = server.model()
        advanceTimeBy(100.milliseconds)
        assertTrue(model.waitingForQuizStart.first())

        server.startNow()
        advanceTimeBy(10.seconds)

        assertEquals(0, server.delivered)
        assertFalse(model.waitingForQuizStart.first())
    }

    @Test
    fun `a quiz that does not start is loaded only once more`() = runTest(dispatcher) {
        val server = Server(this, subscriptionLatency = 10.milliseconds)
        val model = server.model()
        advanceTimeBy(1.seconds)
        val requestsBefore = server.requests

        advanceTimeBy(10.minutes)

        assertEquals(requestsBefore + 1, server.requests)
        assertTrue(model.waitingForQuizStart.first())
    }

    private class Server(private val scope: TestScope, private val subscriptionLatency: Duration) {
        private val announcements = MutableSharedFlow<QuizExercise>()
        private var started = false
        var delivered = 0
        var requests = 0
        private val begin = Clock.System.now()
        private val session = ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")
        private val question = MultipleChoiceQuizQuestion(id = 7, answerOptions = listOf(MultipleChoiceQuizQuestion.AnswerOption(id = 101)))
        private val clock = object : Clock {
            override fun now() = begin + scope.testScheduler.currentTime.milliseconds
        }
        private var startTime = begin

        private fun quiz() = QuizExercise(
            id = 42, duration = 3600, quizMode = QuizExercise.QuizMode.SYNCHRONIZED,
            quizQuestions = if (started) listOf(question) else emptyList(),
            quizBatches = if (started) listOf(QuizExercise.QuizBatch(id = 1, started = true, startTime = startTime)) else emptyList(),
        )

        suspend fun startNow() {
            started = true
            startTime = clock.now()
            delivered = announcements.subscriptionCount.value
            announcements.emit(quiz())
        }

        private val participationService = object : ParticipationService {
            override val onArtemisContextChanged = flowOf(session)
            override suspend fun findParticipation(exerciseId: Long): NetworkResponse<Participation> {
                requests++
                val answer = StudentParticipation.StudentParticipationImpl(
                    id = 9, initializationState = Participation.InitializationState.INITIALIZED, exercise = quiz(),
                    submissions = listOf(QuizSubmission(id = 3, submitted = false)),
                )
                delay(20.milliseconds)
                return NetworkResponse.Response(answer)
            }
        }
        private val uploads = object : QuizParticipationService {
            override suspend fun saveForLiveMode(submission: QuizSubmission, exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<Submission> = NetworkResponse.Response(submission)
            override suspend fun submitForLiveMode(submission: QuizSubmission, exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<Submission> = NetworkResponse.Response(submission)
            override suspend fun submitForPractice(submission: QuizSubmission, exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<Result> = error("no practice")
        }
        private val exerciseService = object : QuizExerciseService {
            override suspend fun findReviewAttempts(exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<List<QuizReviewAttempt>> = error("no review")
            override suspend fun findResultParticipation(exerciseId: Long, serverUrl: String, authToken: String, participationId: Long?, submissionId: Int?): NetworkResponse<Participation> = error("no review")
            override suspend fun findForStudent(exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<QuizExercise> = error("no practice")
            override suspend fun join(exerciseId: Long, password: String, serverUrl: String, authToken: String): NetworkResponse<QuizExercise.QuizBatch> = error("not joining")
        }
        private val configuration = object : ServerConfigurationService {
            override val serverUrl = flowOf(session.serverUrl)
            override suspend fun updateServerUrl(serverUrl: String) = Unit
        }
        private val account = object : AccountService {
            override val authenticationData = flowOf(AccountService.AuthenticationData.LoggedIn(session.authToken, session.loginName))
            override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true
            override suspend fun logout() = Unit
        }
        private val network = object : NetworkStatusProvider {
            override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
        }
        private val time = object : ServerTimeService {
            override val onArtemisContextChanged = flowOf(session)
            override fun getServerClock() = getSynchronizedServerClock()
            override fun getSynchronizedServerClock() = flowOf(clock.offsetBy(Duration.ZERO))
        }
        private val websocket = object : WebsocketProvider {
            override val connectionState = MutableStateFlow<WebsocketProvider.WebsocketConnectionState>(WebsocketProvider.WebsocketConnectionState.WithSession(true))
            override val isConnected = flowOf(true)
            override fun <T : Any> subscribe(topic: String, deserializer: DeserializationStrategy<T>): Flow<WebsocketProvider.WebsocketData<T>> = emptyFlow()
            @Suppress("UNCHECKED_CAST")
            override fun <T : Any> subscribeMessage(topic: String, deserializer: DeserializationStrategy<T>): Flow<T> =
                if (topic == "/topic/courses/1/quizExercises") flow {
                    delay(subscriptionLatency)
                    emitAll(announcements as Flow<T>)
                } else emptyFlow()
            override suspend fun <T> convertAndSend(headers: StompSendHeaders, body: T, serializer: SerializationStrategy<T>): StompReceipt? = null
            override fun requestTryReconnect() = Unit
        }

        fun model() = QuizParticipationViewModel(
            courseId = 1, exerciseId = 42, quizType = QuizType.Live, savedStateHandle = SavedStateHandle(),
            quizExerciseService = exerciseService, serverConfigurationService = configuration, accountService = account,
            quizParticipationService = uploads, websocketProvider = websocket, networkStatusProvider = network,
            participationService = participationService, serverTimeService = time,
            coroutineContext = scope.backgroundScope.coroutineContext,
        )
    }
}
