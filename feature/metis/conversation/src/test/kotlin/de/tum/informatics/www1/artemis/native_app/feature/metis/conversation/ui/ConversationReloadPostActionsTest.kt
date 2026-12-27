package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.core.model.account.CourseAccessRights
import de.tum.informatics.www1.artemis.native_app.core.model.account.CourseRole
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActionFlags
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

/**
 * A reload (e.g. after saving a post, or on a websocket reconnect) must not make the post actions flicker:
 * while the reload is loading, the client id and the permission flags keep their last loaded values.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationReloadPostActionsTest {

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default)).also { sessions ->
        runBlocking { sessions.login() }
    }

    private val courseId = 1L

    private val conversationId = 2L

    private val clientId = 20L

    private val testDispatcher = UnconfinedTestDispatcher()

    private val conversation = ChannelChat(
        id = conversationId,
        isChannelModerator = true,
        hasChannelModerationRights = true
    )

    private val account = Account(
        id = clientId,
        courseRoles = listOf(CourseAccessRights(courseId = courseId, roles = setOf(CourseRole.TEACHING_ASSISTANT)))
    )

    private val allowedFlags = PostActionFlags(
        isAbleToPin = true,
        isAtLeastTutorInCourse = true,
        hasModerationRights = true
    )

    private val revokedFlags = PostActionFlags(
        isAbleToPin = false,
        isAtLeastTutorInCourse = false,
        hasModerationRights = false
    )

    /**
     * Once set, every further account and conversation request waits for this gate and answers with its result,
     * so the reload stays in its loading state until the test completes it.
     */
    private var reloadGate: CompletableDeferred<Boolean>? = null

    private val conversationService = mockk<ConversationService>(relaxed = true) {
        coEvery { getConversations(any(), any(), any()) } coAnswers {
            if (awaitReloadGate()) {
                NetworkResponse.Response(listOf<Conversation>(conversation))
            } else {
                NetworkResponse.Failure(RuntimeException("Reload failed"))
            }
        }
    }

    private val accountDataService = object : AccountDataService {
        override val onArtemisContextChanged = flowOf<ArtemisContext.LoggedIn>(
            ArtemisContextImpl.LoggedIn("serverUrl", "authToken", "login")
        )

        override suspend fun getAccountData(): NetworkResponse<Account> = if (awaitReloadGate()) {
            NetworkResponse.Response(account)
        } else {
            NetworkResponse.Failure(RuntimeException("Reload failed"))
        }

        override suspend fun getCachedAccountData(): Account = account

        override suspend fun updateAiSelection(selection: AiSelectionDecision): AiSelectionUpdateResult =
            AiSelectionUpdateResult.Rejected
    }

    private val viewModel = ConversationViewModel(
        courseId = courseId,
        conversationId = conversationId,
        initialPostId = null,
        websocketProvider = mockk<WebsocketProvider>(relaxed = true) {
            every { connectionState } returns emptyFlow()
            every { isConnected } returns flowOf(true)
        },
        metisModificationService = mockk(relaxed = true),
        metisStorageService = mockk<MetisStorageService>(relaxed = true) {
            every { getLatestKnownPost(any(), any(), any()) } returns flowOf(null)
        },
        savedPostService = mockk(relaxed = true),
        serverConfigurationService = mockk<ServerConfigurationService> {
            every { serverUrl } returns flowOf("https://artemis.example/")
            every { host } returns flowOf("artemis.example")
        },
        accountService = mockk<AccountService> {
            every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("token", "user"))
        },
        networkStatusProvider = NetworkStatusProviderStub(),
        conversationService = conversationService,
        replyTextStorageService = mockk(relaxed = true),
        courseService = mockk(relaxed = true) { every { onArtemisContextChanged } returns emptyFlow() },
        createPostService = mockk(relaxed = true),
        faqRepository = mockk(relaxed = true),
        accountDataService = accountDataService,
        metisService = mockk(relaxed = true),
        sessionGate = sessions.gate,
        pendingConversationShares = PendingConversationShares(),
        applicationContext = RuntimeEnvironment.getApplication(),
        coroutineContext = testDispatcher
    )

    @After
    fun tearDown() {
        viewModel.forwardMessageUseCase.viewModelScope.cancel()
        viewModel.viewModelScope.cancel()
    }

    @Test
    fun `test GIVEN loaded post action inputs WHEN a reload is loading or succeeds THEN they keep their values`() =
        runTest(testDispatcher) {
            loadInitially()

            val gate = CompletableDeferred<Boolean>()
            reloadGate = gate
            viewModel.onRequestReload()
            advanceUntilIdle()

            assertIs<DataState.Loading<*>>(viewModel.clientId.value)
            assertIs<DataState.Loading<*>>(viewModel.conversation.value)
            assertPostActionInputs(expectedClientId = clientId, expectedFlags = allowedFlags)

            gate.complete(true)
            advanceUntilIdle()

            assertIs<DataState.Success<*>>(viewModel.clientId.value)
            assertIs<DataState.Success<*>>(viewModel.conversation.value)
            assertPostActionInputs(expectedClientId = clientId, expectedFlags = allowedFlags)
        }

    @Test
    fun `test GIVEN loaded post action inputs WHEN a reload fails THEN they are revoked`() =
        runTest(testDispatcher) {
            loadInitially()

            val gate = CompletableDeferred<Boolean>()
            reloadGate = gate
            viewModel.onRequestReload()
            advanceUntilIdle()
            gate.complete(false)
            advanceUntilIdle()

            assertPostActionInputs(expectedClientId = 0L, expectedFlags = revokedFlags)
        }

    private fun TestScope.loadInitially() {
        // The client id is shared lazily, so it only starts loading once someone collects it, as the UI does.
        backgroundScope.launch { viewModel.clientIdOrDefault.collect { } }
        advanceUntilIdle()

        assertPostActionInputs(expectedClientId = clientId, expectedFlags = allowedFlags)
    }

    private fun assertPostActionInputs(expectedClientId: Long, expectedFlags: PostActionFlags) {
        assertEquals(expectedClientId, viewModel.clientIdOrDefault.value)
        assertEquals(expectedFlags, viewModel.postActionFlags.value)
    }

    private suspend fun awaitReloadGate(): Boolean = reloadGate?.await() ?: true
}
