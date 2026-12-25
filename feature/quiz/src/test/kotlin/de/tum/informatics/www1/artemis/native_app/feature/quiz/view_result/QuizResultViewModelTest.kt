package de.tum.informatics.www1.artemis.native_app.feature.quiz.view_result

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.ParticipationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.feature.quiz.QuizType
import de.tum.informatics.www1.artemis.native_app.feature.quiz.service.QuizExerciseService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class QuizResultViewModelTest {

    private val login = ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")
    private val context = MutableStateFlow<ArtemisContext>(login)

    private val graded = QuizReviewAttempt(participationId = 1, submissionId = 11, resultId = 21, rated = true, practice = false, null, null)
    private val practice = QuizReviewAttempt(participationId = 2, submissionId = 12, resultId = 22, rated = false, practice = true, null, null)

    /** The participation of every attempt that was loaded. */
    private val loaded = mutableListOf<Long?>()

    private val quizExerciseService = object : QuizExerciseService {
        override suspend fun findReviewAttempts(exerciseId: Long, serverUrl: String, authToken: String) =
            NetworkResponse.Response(listOf(graded, practice))

        override suspend fun findResultParticipation(
            exerciseId: Long, serverUrl: String, authToken: String, participationId: Long?, submissionId: Int?,
        ): NetworkResponse<Participation> {
            loaded += participationId
            return NetworkResponse.Response(StudentParticipation.StudentParticipationImpl())
        }

        override suspend fun findForStudent(exerciseId: Long, serverUrl: String, authToken: String): NetworkResponse<QuizExercise> =
            error("not practicing")

        override suspend fun join(
            exerciseId: Long, password: String, serverUrl: String, authToken: String,
        ): NetworkResponse<QuizExercise.QuizBatch> = error("not joining")
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun attemptsLoadedAfter(change: ArtemisContext): List<Long?> {
        val viewModel = QuizResultViewModel(
            exerciseId = 1,
            quizType = QuizType.ViewResults,
            quizExerciseService = quizExerciseService,
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus = flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            serverConfigurationService = object : ServerConfigurationService {
                override val serverUrl = flowOf(login.serverUrl)
                override suspend fun updateServerUrl(serverUrl: String) = Unit
            },
            accountService = object : AccountService {
                override val authenticationData = emptyFlow<AccountService.AuthenticationData>()
                override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true
                override suspend fun logout() = Unit
            },
            participationService = object : ParticipationService {
                override val onArtemisContextChanged = emptyFlow<ArtemisContext.LoggedIn>()
                override suspend fun findParticipation(exerciseId: Long) = error("not a live quiz")
            },
            reviewContextProvider = object : ArtemisContextProvider {
                override val stateFlow = context
                override fun setCourseId(courseId: Long) = Unit
                override fun clearCourseId() = Unit
            }
        )
        viewModel.onSelectReviewAttempt(practice)
        context.value = change
        return loaded
    }

    @Test
    fun `the selected attempt stays selected when the server renews the token`() {
        assertEquals(listOf(1L, 2L, 2L), attemptsLoadedAfter(login.copy(authToken = "renewed")))
    }

    @Test
    fun `another account starts with its default attempt`() {
        assertEquals(listOf(1L, 2L, 1L), attemptsLoadedAfter(login.copy(loginName = "other")))
    }
}
