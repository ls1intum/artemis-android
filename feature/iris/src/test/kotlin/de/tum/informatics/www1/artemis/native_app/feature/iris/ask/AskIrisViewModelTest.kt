package de.tum.informatics.www1.artemis.native_app.feature.iris.ask

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.CourseServiceFake
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.feature.iris.FakeIrisService
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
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
        val viewModel = openButton()

        viewModel.ask()
        viewModel.ask()
        assertTrue(viewModel.state.value.isOpening)
        runCurrent()

        assertEquals(listOf("current Lecture 7"), service.calls)
        assertEquals(AskIrisEvent.OpenChat(9), viewModel.events.first())
        assertFalse(viewModel.state.value.isOpening)
    }

    @Test
    fun `without consent the tab is opened and no chat is created`() = runTest {
        onServer = AiSelectionDecision.NoAi
        val viewModel = openButton()

        viewModel.ask()
        runCurrent()

        assertEquals(AskIrisEvent.OpenIrisTab, viewModel.events.first())
        assertTrue(service.calls.isEmpty())
    }

    @Test
    fun `consent given on another device counts`() = runTest {
        cached = AiSelectionDecision.NoAi
        val viewModel = openButton()

        viewModel.ask()
        runCurrent()

        assertEquals(AskIrisEvent.OpenChat(9), viewModel.events.first())
    }

    @Test
    fun `a failure is shown and the button can be used again`() = runTest {
        service.onCreate = { FakeIrisService.offline() }
        val viewModel = openButton()

        viewModel.ask()
        runCurrent()
        assertEquals(AskIrisState(isAvailable = true, isOpening = false, hasFailed = true), viewModel.state.value)

        viewModel.dismissFailure()
        viewModel.ask()
        runCurrent()
        assertEquals(2, service.calls.size)
    }

    private fun TestScope.openButton(hasIris: Boolean = true): AskIrisViewModel {
        val viewModel = AskIrisViewModel(
            courseId = 3,
            context = IrisContext(IrisChatMode.Lecture, 7, "Lorem"),
            courseService = CourseServiceFake(Course(id = 3, irisEnabled = hasIris)),
            accountDataService = accountDataService,
            irisService = service,
            coroutineContext = StandardTestDispatcher(testScheduler)
        )
        runCurrent()
        return viewModel
    }

    private val accountDataService = object : AccountDataService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

        override suspend fun getAccountData(): NetworkResponse<Account> =
            NetworkResponse.Response(Account(selectedLLMUsage = onServer))

        override suspend fun getCachedAccountData(): Account? = cached?.let { Account(selectedLLMUsage = it) }

        override suspend fun updateAiSelection(selection: AiSelectionDecision): AiSelectionUpdateResult = error("Not used")
    }
}
