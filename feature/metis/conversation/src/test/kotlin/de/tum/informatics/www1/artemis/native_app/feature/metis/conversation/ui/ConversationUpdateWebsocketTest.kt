package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.DeserializationStrategy
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationUpdateWebsocketTest {

    @Test
    fun `update of another conversation does not replace the open conversation`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.emit(ChannelChat(id = OTHER_CONVERSATION_ID, name = "other", isArchived = true), MetisCrudAction.UPDATE)

            assertEquals(OPEN_CONVERSATION, fixture.latestConversation())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `update of the open conversation replaces the open conversation`() = runTest {
        val fixture = Fixture(this)
        try {
            val renamed = OPEN_CONVERSATION.copy(name = "renamed", isArchived = true)
            fixture.emit(renamed, MetisCrudAction.UPDATE)

            assertEquals(renamed, fixture.latestConversation())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `removal from the open conversation is reported once`() = runTest {
        val fixture = Fixture(this)
        try {
            var removals = 0
            backgroundScope.launch { fixture.viewModel.conversationRemoved.collect { removals++ } }
            runCurrent()

            fixture.emit(OPEN_CONVERSATION, MetisCrudAction.DELETE)

            assertEquals(1, removals)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `removal from another conversation and other actions on the open conversation are not reported`() = runTest {
        val fixture = Fixture(this)
        try {
            var removals = 0
            backgroundScope.launch { fixture.viewModel.conversationRemoved.collect { removals++ } }
            runCurrent()

            fixture.emit(ChannelChat(id = OTHER_CONVERSATION_ID), MetisCrudAction.DELETE)
            fixture.emit(OPEN_CONVERSATION, MetisCrudAction.UPDATE)
            fixture.emit(OPEN_CONVERSATION, MetisCrudAction.CREATE)

            assertEquals(0, removals)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun `removal while nobody observes is not reported to a later observer of the same view model`() = runTest {
        val fixture = Fixture(this)
        try {
            var removals = 0
            val firstCollector = backgroundScope.launch { fixture.viewModel.conversationRemoved.collect { removals++ } }
            runCurrent()
            firstCollector.cancel()
            runCurrent()

            fixture.emit(OPEN_CONVERSATION, MetisCrudAction.DELETE)
            fixture.emit(OPEN_CONVERSATION, MetisCrudAction.CREATE)
            backgroundScope.launch { fixture.viewModel.conversationRemoved.collect { removals++ } }
            runCurrent()

            assertEquals(0, removals)

            fixture.emit(OPEN_CONVERSATION, MetisCrudAction.DELETE)

            assertEquals(1, removals)
        } finally {
            fixture.close()
        }
    }

    private class Fixture(private val scope: TestScope) {
        private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default)).also { sessions ->
            runBlocking { sessions.login() }
        }
        private val conversationUpdates = MutableSharedFlow<ConversationWebsocketDto>()
        val viewModel: ConversationViewModel

        init {
            val dispatcher = StandardTestDispatcher(scope.testScheduler)
            Dispatchers.setMain(dispatcher)
            viewModel = ConversationViewModel(
                courseId = COURSE_ID,
                conversationId = OPEN_CONVERSATION.id,
                initialPostId = null,
                websocketProvider = mockk<WebsocketProvider>(relaxed = true) {
                    every { connectionState } returns emptyFlow()
                    every { isConnected } returns flowOf(true)
                    every {
                        subscribeMessage(
                            WebsocketTopic.getConversationMetaUpdateTopic(COURSE_ID, CLIENT_ID),
                            any<DeserializationStrategy<ConversationWebsocketDto>>()
                        )
                    } returns conversationUpdates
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
                conversationService = mockk<ConversationService>(relaxed = true) {
                    coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Response(listOf(OPEN_CONVERSATION))
                },
                replyTextStorageService = mockk(relaxed = true),
                courseService = mockk(relaxed = true) { every { onArtemisContextChanged } returns emptyFlow() },
                createPostService = mockk(relaxed = true),
                faqRepository = mockk(relaxed = true),
                accountDataService = AccountDataServiceStub(Account(id = CLIENT_ID)),
                metisService = mockk(relaxed = true) {
                    coEvery { getPosts(any(), any(), any(), any(), any()) } returns NetworkResponse.Response(emptyList())
                },
                sessionGate = sessions.gate,
                pendingConversationShares = PendingConversationShares(),
                applicationContext = RuntimeEnvironment.getApplication(),
                coroutineContext = dispatcher
            )
            scope.runCurrent()
            assertEquals(OPEN_CONVERSATION, latestConversation())
        }

        suspend fun emit(conversation: Conversation, action: MetisCrudAction) {
            conversationUpdates.emit(ConversationWebsocketDto(conversation, action))
            scope.runCurrent()
        }

        fun latestConversation(): Conversation? =
            (viewModel.latestUpdatedConversation.value as? DataState.Success)?.data

        fun close() {
            viewModel.forwardMessageUseCase.viewModelScope.cancel()
            viewModel.viewModelScope.cancel()
            Dispatchers.resetMain()
        }
    }

    private companion object {
        const val COURSE_ID = 1L
        const val CLIENT_ID = 20L
        const val OTHER_CONVERSATION_ID = 3L
        val OPEN_CONVERSATION = ChannelChat(id = 2, name = "open")
    }
}
