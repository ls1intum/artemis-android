package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The state of the picker of one share to the app itself, while the queue, the login and the server change.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class SharePickerRequestViewModelTest {

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val shares = PendingConversationShares()

    private val serverConfigurationService = object : ServerConfigurationService {
        override val serverUrl: Flow<String> = flowOf("https://artemis.example/")
        override suspend fun updateServerUrl(serverUrl: String) = Unit
    }

    private val key = PendingConversationShares.Key("artemis.example", 3, 11)

    private val viewModels = mutableListOf<SharePickerRequestViewModel>()

    /**
     * Ends the session, if any, and starts a new one.
     */
    private fun signIn(loginName: String = "user"): SessionToken = runBlocking {
        sessions.logout()
        sessions.loginRenewable(loginName).token
    }

    private fun signOut() = runBlocking { sessions.logout() }

    private fun currentToken(): SessionToken = checkNotNull(sessions.gate.currentSnapshot()).token

    @Before
    fun setUp() {
        signIn()
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun addRequest(text: String = "Shared", token: SessionToken = currentToken()): String = shares.addRequest(text, token)

    private fun TestScope.open(requestId: String): SharePickerRequestViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = SharePickerRequestViewModel(requestId, shares, sessions.gate, serverConfigurationService)
        viewModels += viewModel
        runCurrent()
        return viewModel
    }

    @Test
    fun `the picker of a waiting request picks`() = runTest {
        val viewModel = open(addRequest())

        assertEquals(SharePickerRequestViewModel.State.Picking(), viewModel.state.value)
    }

    @Test
    fun `the picker of an unknown request leaves without a change to the queue`() = runTest {
        val id = addRequest()
        val viewModel = open("unknown")

        assertEquals(SharePickerRequestViewModel.State.Left, viewModel.state.value)
        assertEquals(listOf(id), shares.state.value.requests.map { it.id })
    }

    @Test
    fun `the picker of a request of another login leaves and keeps the request`() = runTest {
        val id = addRequest(token = currentToken().copy(generation = 0))
        val viewModel = open(id)

        assertEquals(SharePickerRequestViewModel.State.Left, viewModel.state.value)
        assertEquals(listOf(id), shares.state.value.requests.map { it.id })
    }

    @Test
    fun `the picker of a request of a cleared generation leaves`() = runTest {
        val viewModel = open(addRequest().also { shares.clear() })

        assertEquals(SharePickerRequestViewModel.State.Left, viewModel.state.value)
    }

    @Test
    fun `an evicted request expires its open picker`() = runTest {
        val viewModel = open(addRequest())

        repeat(3) { addRequest("Later $it") }
        runCurrent()

        assertEquals(SharePickerRequestViewModel.State.Expired, viewModel.state.value)
    }

    @Test
    fun `a logout, another login, another server or a clear leave the picker`() = runTest {
        val changes = listOf<Pair<String, () -> Unit>>(
            "logout" to { signOut() },
            "other session" to { signIn() },
            "other account" to { signIn("other") },
            "other server" to { runBlocking { sessions.gate.changeServer("https://other.example/") {} } },
            "clear" to { shares.clear() }
        )
        changes.forEach { (case, change) ->
            signIn()
            val viewModel = open(addRequest())

            change()
            runCurrent()

            assertEquals(SharePickerRequestViewModel.State.Left, viewModel.state.value, case)
        }
    }

    @Test
    fun `renewing the login keeps the picker and its share`() = runTest {
        val viewModel = open(addRequest())

        runBlocking { sessions.renew() }
        runCurrent()
        assertEquals(SharePickerRequestViewModel.State.Picking(), viewModel.state.value)

        viewModel.assign(courseId = 3, conversationId = 11)
        runCurrent()
        assertEquals(SharePickerRequestViewModel.State.Assigned(3, 11), viewModel.state.value)
        assertEquals("Shared", shares.take(key, currentToken())?.text)
    }

    @Test
    fun `assigning moves the share to the conversation and keeps the result until the navigation`() = runTest {
        val id = addRequest()
        val viewModel = open(id)

        viewModel.assign(courseId = 3, conversationId = 11)
        runCurrent()

        // The request is gone now, which is no expiry.
        assertEquals(SharePickerRequestViewModel.State.Assigned(3, 11), viewModel.state.value)
        assertEquals(emptyList(), shares.state.value.requests)
        assertEquals("Shared", shares.take(key, currentToken())?.text)

        viewModel.onNavigated()
        assertEquals(SharePickerRequestViewModel.State.Navigated, viewModel.state.value)
    }

    @Test
    fun `a logout after the assignment still leaves the picker`() = runTest {
        val viewModel = open(addRequest())
        viewModel.assign(courseId = 3, conversationId = 11)
        runCurrent()

        signOut()
        runCurrent()

        assertEquals(SharePickerRequestViewModel.State.Left, viewModel.state.value)
    }

    @Test
    fun `an assignment checks the login that is signed in when it runs`() = runTest {
        val id = addRequest()
        val viewModel = open(id)

        // Assigned before the picker sees the new login.
        signIn()
        viewModel.assign(courseId = 3, conversationId = 11)
        runCurrent()

        assertEquals(SharePickerRequestViewModel.State.Left, viewModel.state.value)
        assertEquals(emptyMap(), shares.state.value.entries)
    }

    @Test
    fun `a full conversation keeps the picker and its request`() = runTest {
        (1..5).forEach { shares.add(key, "Share $it", currentToken()) }
        val id = addRequest()
        val viewModel = open(id)

        viewModel.assign(courseId = 3, conversationId = 11)
        runCurrent()

        val state = viewModel.state.value as SharePickerRequestViewModel.State.Picking
        assertEquals(11L, state.fullConversationIdIn(3))
        // Another course has a conversation 11 of its own, which takes shares.
        assertNull(state.fullConversationIdIn(1))
        assertEquals(listOf(id), shares.state.value.requests.map { it.id })
    }

    @Test
    fun `a request evicted during the assignment expires the picker`() = runTest {
        val viewModel = open(addRequest())

        viewModel.assign(courseId = 3, conversationId = 11)
        repeat(3) { addRequest("Later $it") }
        runCurrent()

        assertEquals(SharePickerRequestViewModel.State.Expired, viewModel.state.value)
        assertNull(shares.take(key, currentToken()))
    }

    @Test
    fun `closing the picker discards only its request`() = runTest {
        val other = addRequest("Other")
        val viewModel = open(addRequest())

        viewModel.discard()
        runCurrent()

        assertEquals(SharePickerRequestViewModel.State.Left, viewModel.state.value)
        assertEquals(listOf(other), shares.state.value.requests.map { it.id })
    }

    @Test
    fun `a picker opened again after the assignment leaves`() = runTest {
        val id = addRequest()
        val first = open(id)
        first.assign(courseId = 3, conversationId = 11)
        runCurrent()

        // E.g. a fresh process restored the picker, or the app launched the link again.
        val second = open(id)

        assertEquals(SharePickerRequestViewModel.State.Left, second.state.value)
        assertEquals(SharePickerRequestViewModel.State.Assigned(3, 11), first.state.value)
    }
}
