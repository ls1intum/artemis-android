package de.tum.informatics.www1.artemis.native_app.feature.iris.ask

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseAvailableTabs
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.feature.iris.FakeIrisService
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSession
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AskIrisViewModelTest {

    private val service = FakeIrisService()
    private var cached: AiSelectionDecision? = null
    private var onServer: AiSelectionDecision? = AiSelectionDecision.CloudAi

    @Test
    fun `the button is only available in a course with Iris`() = runTest {
        assertTrue(openButton(hasIris = true).state.value.isAvailable)
        assertFalse(openButton(hasIris = false).state.value.isAvailable)
    }

    @Test
    fun `the chat about the lecture is opened once`() = runTest {
        val session = CompletableDeferred<IrisSession>()
        service.onCreate = { NetworkResponse.Response(session.await()) }
        val viewModel = openButton()

        val first = async { viewModel.ask() }
        val second = async { viewModel.ask() }
        runCurrent()
        session.complete(IrisSession(id = 9))

        assertEquals(AskIrisTarget.Chat(9), first.await())
        assertNull(second.await())
        assertEquals(listOf("current Lecture 7"), service.calls)
        assertFalse(viewModel.state.value.isOpening)
    }

    @Test
    fun `without consent the tab is opened and no chat is created`() = runTest {
        onServer = AiSelectionDecision.NoAi

        assertEquals(AskIrisTarget.IrisTab, openButton().ask())
        assertTrue(service.calls.isEmpty())
    }

    @Test
    fun `consent given on another device counts`() = runTest {
        cached = AiSelectionDecision.NoAi

        assertEquals(AskIrisTarget.Chat(9), openButton().ask())
    }

    @Test
    fun `a failure is shown and the button can be used again`() = runTest {
        service.onCreate = { FakeIrisService.offline() }
        val viewModel = openButton()

        assertNull(viewModel.ask())
        assertEquals(AskIrisState(isAvailable = true, isOpening = false, hasFailed = true), viewModel.state.value)

        viewModel.dismissFailure()
        service.onCreate = { NetworkResponse.Response(IrisSession(id = 9)) }
        assertEquals(AskIrisTarget.Chat(9), viewModel.ask())
    }

    @Test
    fun `the button can be used again after it was left while opening`() = runTest {
        service.onCreate = { awaitCancellation() }
        val viewModel = openButton()
        val asking = launch { viewModel.ask() }
        runCurrent()
        assertTrue(viewModel.state.value.isOpening)

        asking.cancelAndJoin()

        assertEquals(AskIrisState(isAvailable = true), viewModel.state.value)
    }

    private fun TestScope.openButton(hasIris: Boolean = true): AskIrisViewModel {
        val viewModel = AskIrisViewModel(
            courseId = 3,
            context = IrisContext(IrisChatMode.Lecture, 7, "Lorem"),
            courseService = courseService(hasIris),
            accountDataService = accountDataService,
            irisService = service,
            coroutineContext = StandardTestDispatcher(testScheduler)
        )
        runCurrent()
        return viewModel
    }

    private fun courseService(hasIris: Boolean) = object : CourseService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

        override suspend fun getCourse(courseId: Long): NetworkResponse<Course> = error("Not used")

        override suspend fun getCourseWithContent(courseId: Long): NetworkResponse<Course> = error("Not used")

        override suspend fun getAvailableTabs(courseId: Long): NetworkResponse<CourseAvailableTabs> =
            NetworkResponse.Response(CourseAvailableTabs(iris = hasIris))
    }

    private val accountDataService = object : AccountDataService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

        override suspend fun getAccountData(): NetworkResponse<Account> =
            NetworkResponse.Response(Account(selectedLLMUsage = onServer))

        override suspend fun getCachedAccountData(): Account? = cached?.let { Account(selectedLLMUsage = it) }

        override suspend fun updateAiSelection(selection: AiSelectionDecision): AiSelectionUpdateResult = error("Not used")
    }
}
