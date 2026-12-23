package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.members

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.testing.asSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.members.ConversationMembersViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.overview.ConversationSettingsViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.DeserializationStrategy
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * The member list of the conversation settings must follow changes made by other users, which the server announces
 * with an UPDATE of the conversation on the user's conversation membership topic.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationMembersLiveUpdateTest {

    private companion object {
        const val COURSE_ID = 1L
        const val CONVERSATION_ID = 2L
        const val OTHER_CONVERSATION_ID = 3L
        const val CLIENT_ID = 7L
    }

    private val alice = ConversationUser(id = 10, username = "alice", name = "Alice")
    private val bob = ConversationUser(id = 11, username = "bob", name = "Bob")
    private val carol = ConversationUser(id = 12, username = "carol", name = "Carol")

    private var serverMembers = listOf(alice, bob)
    private var accountAvailable = true
    private var getMembersCalls = 0

    /** While set, the server does not answer requests for the conversation and its members. */
    private var pendingAnswer: CompletableDeferred<Unit>? = null

    private val conversationUpdates = MutableSharedFlow<ConversationWebsocketDto>()

    private val conversationService = mockk<ConversationService> {
        coEvery { getConversations(COURSE_ID, any(), any()) } coAnswers {
            pendingAnswer?.await()
            NetworkResponse.Response(
                listOf(
                    ChannelChat(id = CONVERSATION_ID, name = "general", numberOfMembers = serverMembers.size),
                    ChannelChat(id = OTHER_CONVERSATION_ID, name = "other")
                )
            )
        }
        coEvery { getMembers(COURSE_ID, CONVERSATION_ID, any(), any(), any(), any(), any()) } coAnswers {
            getMembersCalls++
            pendingAnswer?.await()
            val size = arg<Int>(3)
            val page = arg<Int>(4)
            NetworkResponse.Response(serverMembers.drop(page * size).take(size))
        }
    }

    private val accountDataService = mockk<AccountDataService> {
        every { onArtemisContextChanged } returns flowOf(ArtemisContextImpl.LoggedIn("https://example.com", "", "user"))
        coEvery { getAccountData() } answers {
            if (accountAvailable) {
                NetworkResponse.Response(Account(id = CLIENT_ID, username = "user"))
            } else {
                NetworkResponse.Failure(RuntimeException("account not available"))
            }
        }
    }

    private val accountService = mockk<AccountService> {
        every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("", "user"))
    }

    private val serverConfigurationService = mockk<ServerConfigurationService> {
        every { serverUrl } returns flowOf("https://example.com")
    }

    private val networkStatusProvider = mockk<NetworkStatusProvider> {
        every { currentNetworkStatus } returns flowOf(NetworkStatusProvider.NetworkStatus.Internet)
    }

    private val websocketProvider = mockk<WebsocketProvider> {
        every {
            subscribeMessage(
                WebsocketTopic.getConversationMetaUpdateTopic(COURSE_ID, CLIENT_ID),
                any<DeserializationStrategy<ConversationWebsocketDto>>()
            )
        } returns conversationUpdates
    }

    private val viewModels = mutableListOf<ViewModel>()

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    @Test
    fun `update of the open conversation reloads the member list`() = runTest {
        val viewModel = createMembersViewModel()
        assertEquals(listOf(alice, bob), viewModel.membersPagingData.asSnapshot())

        serverMembers = listOf(alice, bob, carol)
        sendUpdate(CONVERSATION_ID)

        assertEquals(listOf(alice, bob, carol), viewModel.membersPagingData.asSnapshot())
        assertEquals(3, (viewModel.conversation.value.orNull() as ChannelChat).numberOfMembers)
    }

    @Test
    fun `update of another conversation does not reload the member list`() = runTest {
        val viewModel = createMembersViewModel()
        viewModel.membersPagingData.asSnapshot()
        val membersCallsBefore = getMembersCalls

        serverMembers = listOf(alice, carol)
        sendUpdate(OTHER_CONVERSATION_ID)

        assertEquals(membersCallsBefore, getMembersCalls)
        assertEquals(listOf(alice, bob), viewModel.membersPagingData.asSnapshot())
    }

    @Test
    fun `create and delete of the open conversation do not reload the member list`() = runTest {
        val viewModel = createMembersViewModel()
        viewModel.membersPagingData.asSnapshot()
        val membersCallsBefore = getMembersCalls

        serverMembers = listOf(alice, carol)
        sendUpdate(CONVERSATION_ID, MetisCrudAction.CREATE)
        assertEquals(listOf(alice, bob), viewModel.membersPagingData.asSnapshot())
        sendUpdate(CONVERSATION_ID, MetisCrudAction.DELETE)
        assertEquals(listOf(alice, bob), viewModel.membersPagingData.asSnapshot())

        assertEquals(membersCallsBefore, getMembersCalls)
    }

    @Test
    fun `update after a removal on a later page reloads from the first page`() = runTest {
        serverMembers = (1L..40L).map { ConversationUser(id = it, username = "user$it") }
        val viewModel = createMembersViewModel()
        viewModel.membersPagingData.asSnapshot { scrollTo(30) }

        serverMembers = serverMembers.take(5)
        sendUpdate(CONVERSATION_ID)

        assertEquals(serverMembers, viewModel.membersPagingData.asSnapshot())
    }

    @Test
    fun `update of the open conversation reloads the member preview of the settings`() = runTest {
        val viewModel = createSettingsViewModel()
        assertEquals(listOf(alice, bob), viewModel.previewMembers.value.orNull())

        serverMembers = listOf(alice, carol)
        sendUpdate(CONVERSATION_ID)

        assertEquals(listOf(alice, carol), viewModel.previewMembers.value.orNull())
    }

    @Test
    fun `an update keeps the shown data until the new data is loaded`() = runTest {
        val viewModel = createSettingsViewModel()
        val answer = CompletableDeferred<Unit>().also { pendingAnswer = it }

        serverMembers = listOf(alice, bob, carol)
        sendUpdate(CONVERSATION_ID)

        assertEquals(listOf(alice, bob), viewModel.previewMembers.value.orNull())
        assertEquals(2, (viewModel.conversation.value.orNull() as ChannelChat).numberOfMembers)

        answer.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(alice, bob, carol), viewModel.previewMembers.value.orNull())
        assertEquals(3, (viewModel.conversation.value.orNull() as ChannelChat).numberOfMembers)
    }

    @Test
    fun `a requested reload shows that it is loading`() = runTest {
        val viewModel = createSettingsViewModel()
        pendingAnswer = CompletableDeferred()

        viewModel.onRequestReload()
        advanceUntilIdle()

        assertEquals(true, viewModel.previewMembers.value is DataState.Loading)
        assertEquals(true, viewModel.conversation.value is DataState.Loading)
    }

    @Test
    fun `updates are received once the account could be loaded on retry`() = runTest {
        accountAvailable = false
        val viewModel = createSettingsViewModel()
        assertEquals(true, viewModel.clientUsername.value is DataState.Failure)

        accountAvailable = true
        viewModel.onRequestReload()
        advanceUntilIdle()

        serverMembers = listOf(alice, carol)
        sendUpdate(CONVERSATION_ID)

        assertEquals(listOf(alice, carol), viewModel.previewMembers.value.orNull())
    }

    private fun TestScope.createMembersViewModel(): ConversationMembersViewModel {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        return ConversationMembersViewModel(
            initialCourseId = COURSE_ID,
            initialConversationId = CONVERSATION_ID,
            conversationService = conversationService,
            accountService = accountService,
            serverConfigurationService = serverConfigurationService,
            networkStatusProvider = networkStatusProvider,
            accountDataService = accountDataService,
            websocketProvider = websocketProvider,
            savedStateHandle = SavedStateHandle(),
            coroutineContext = dispatcher
        ).also {
            viewModels += it
            advanceUntilIdle()
        }
    }

    private fun TestScope.createSettingsViewModel(): ConversationSettingsViewModel {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)
        return ConversationSettingsViewModel(
            initialCourseId = COURSE_ID,
            initialConversationId = CONVERSATION_ID,
            conversationService = conversationService,
            accountService = accountService,
            serverConfigurationService = serverConfigurationService,
            networkStatusProvider = networkStatusProvider,
            accountDataService = accountDataService,
            websocketProvider = websocketProvider,
            savedStateHandle = SavedStateHandle(),
            coroutineContext = dispatcher
        ).also {
            viewModels += it
            advanceUntilIdle()
        }
    }

    private suspend fun TestScope.sendUpdate(
        conversationId: Long,
        action: MetisCrudAction = MetisCrudAction.UPDATE
    ) {
        advanceUntilIdle()
        conversationUpdates.emit(
            ConversationWebsocketDto(ChannelChat(id = conversationId, name = "changed"), action)
        )
        advanceUntilIdle()
    }
}
