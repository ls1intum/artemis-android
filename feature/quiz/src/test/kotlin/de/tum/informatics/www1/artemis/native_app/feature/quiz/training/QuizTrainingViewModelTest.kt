package de.tum.informatics.www1.artemis.native_app.feature.quiz.training

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondOk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
class QuizTrainingViewModelTest {

    private val login = ArtemisContextImpl.Course("https://artemis.example", "token", "student", courseId = 1)
    private val context = MutableStateFlow<ArtemisContext>(login)

    private val viewModel by lazy {
        QuizTrainingViewModel(
            courseId = login.courseId,
            provider = object : KtorProvider {
                override val ktorClient = HttpClient(MockEngine { respondOk() })
            },
            contextProvider = object : ArtemisContextProvider {
                override val stateFlow = context
                override fun setCourseId(courseId: Long) = Unit
                override fun clearCourseId() = Unit
            }
        )
    }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun stageAfter(change: ArtemisContext): TrainingStage {
        viewModel.session
        context.value = change
        return viewModel.session.state.value.stage
    }

    @Test
    fun `the training continues when the server renews the token`() {
        assertEquals(TrainingStage.HOME, stageAfter(login.copy(authToken = "renewed")))
    }

    @Test
    fun `the training ends for another account`() {
        assertEquals(TrainingStage.ACCESS_LOST, stageAfter(login.copy(loginName = "other")))
    }

    @Test
    fun `the training ends for another course`() {
        assertEquals(TrainingStage.ACCESS_LOST, stageAfter(login.copy(courseId = 2)))
    }
}
