package de.tum.informatics.www1.artemis.native_app.feature.iris.list

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.feature.iris.FakeIrisService
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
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
class IrisSessionListViewModelTest {

    private val service = FakeIrisService()
    private var cached: AiSelectionDecision? = null
    private var onServer: AiSelectionDecision? = AiSelectionDecision.CloudAi
    private var isOffline = false

    @Test
    fun `chats are sorted by their last use`() = runTest {
        service.onGetSessions = { NetworkResponse.Response(listOf(session(1, "2026-12-01"), session(2, "2026-12-03"))) }

        assertEquals(listOf(2L, 1L), openList().state.value.displayedSessions.map { it.id })
    }

    @Test
    fun `no chats are loaded without consent`() = runTest {
        onServer = AiSelectionDecision.NoAi

        assertEquals(DataState.Success<AiSelectionDecision?>(AiSelectionDecision.NoAi), openList().state.value.aiSelection)
        assertTrue(service.calls.isEmpty())
    }

    @Test
    fun `consent withdrawn on another device hides the chats`() = runTest {
        cached = AiSelectionDecision.CloudAi
        onServer = AiSelectionDecision.NoAi

        assertEquals(DataState.Success<AiSelectionDecision?>(AiSelectionDecision.NoAi), openList().state.value.aiSelection)
    }

    @Test
    fun `known consent is enough while the account cannot be loaded`() = runTest {
        cached = AiSelectionDecision.LocalAi
        isOffline = true

        assertEquals(DataState.Success<AiSelectionDecision?>(AiSelectionDecision.LocalAi), openList().state.value.aiSelection)
        assertEquals(listOf("sessions"), service.calls)
    }

    @Test
    fun `an unknown decision is a failure and not a refusal`() = runTest {
        isOffline = true

        assertIs<DataState.Failure<*>>(openList().state.value.aiSelection)
    }

    @Test
    fun `a failed refresh keeps the chats`() = runTest {
        service.onGetSessions = { NetworkResponse.Response(listOf(session(1, "2026-12-01"))) }
        val viewModel = openList()

        service.onGetSessions = { FakeIrisService.offline() }
        viewModel.refresh(isRequested = true)
        runCurrent()

        assertEquals(1, viewModel.state.value.displayedSessions.size)
        assertEquals(IrisSessionListState.Notice.NotRefreshed, viewModel.state.value.notice)
        assertEquals(false, viewModel.state.value.isRefreshing)
    }

    @Test
    fun `the search looks at the title and ignores case`() = runTest {
        service.onGetSessions = {
            NetworkResponse.Response(listOf(session(1, "2026-12-01", "Lorem ipsum"), session(2, "2026-12-01", null)))
        }
        val viewModel = openList()

        viewModel.updateQuery("IPSUM ")

        assertEquals(listOf(1L), viewModel.state.value.displayedSessions.map { it.id })
    }

    @Test
    fun `a chat disappears only after the server has deleted it`() = runTest {
        service.onGetSessions = { NetworkResponse.Response(listOf(session(1, "2026-12-01"))) }
        service.onDelete = { FakeIrisService.offline() }
        val viewModel = openList()

        viewModel.delete(1)
        runCurrent()
        assertEquals(1, viewModel.state.value.displayedSessions.size)
        assertEquals(IrisSessionListState.Notice.NotDeleted, viewModel.state.value.notice)

        service.onDelete = { NetworkResponse.Response(Unit) }
        viewModel.delete(1)
        runCurrent()
        assertTrue(viewModel.state.value.displayedSessions.isEmpty())
        assertEquals(IrisSessionListEvent.Deleted(1), viewModel.events.first())
    }

    @Test
    fun `a new chat is created once and opened`() = runTest {
        val viewModel = openList()

        viewModel.createChat()
        viewModel.createChat()
        runCurrent()

        assertEquals(1, service.calls.count { it == "create" })
        assertEquals(IrisSessionListEvent.OpenChat(9), viewModel.events.first())
    }

    @Test
    fun `chats are grouped by calendar days`() {
        val days = listOf("2026-12-26", "2026-12-25", "2026-12-24", "2026-12-19", "2026-12-18", "2026-11-26", "2026-11-25")
        val groups = days
            .mapIndexed { index, day -> session(index.toLong(), day) }
            .groupedByAge(today = LocalDate.parse("2026-12-26"), zone = ZoneId.of("UTC"))

        assertEquals(
            mapOf(
                IrisSessionGroup.Today to listOf(0L),
                IrisSessionGroup.Yesterday to listOf(1L),
                IrisSessionGroup.Last7Days to listOf(2L, 3L),
                IrisSessionGroup.Last30Days to listOf(4L, 5L),
                IrisSessionGroup.Older to listOf(6L)
            ),
            groups.mapValues { (_, sessions) -> sessions.map { it.id } }
        )
    }

    private fun session(id: Long, day: String, title: String? = "Lorem") =
        IrisSessionSummary(id = id, title = title, creationDate = Instant.parse("${day}T23:30:00Z"))

    private fun TestScope.openList(): IrisSessionListViewModel {
        val viewModel = IrisSessionListViewModel(3, service, accountDataService, StandardTestDispatcher(testScheduler))
        viewModel.refresh()
        runCurrent()
        return viewModel
    }

    private val accountDataService = object : AccountDataService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

        override suspend fun getAccountData(): NetworkResponse<Account> =
            if (isOffline) NetworkResponse.Failure(IOException("offline")) else NetworkResponse.Response(Account(selectedLLMUsage = onServer))

        override suspend fun getCachedAccountData(): Account? = cached?.let { Account(selectedLLMUsage = it) }

        override suspend fun updateAiSelection(selection: AiSelectionDecision): AiSelectionUpdateResult = error("Not used")
    }
}
