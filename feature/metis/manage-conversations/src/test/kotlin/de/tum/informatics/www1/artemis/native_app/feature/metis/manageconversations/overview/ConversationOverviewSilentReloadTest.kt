package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.AppForegroundProvider
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AccountAuthority
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider.WebsocketConnectionState
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.ChannelService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.util.ConversationOverviewUtils
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import org.hildan.krossbow.stomp.StompReceipt
import org.hildan.krossbow.stomp.headers.StompSendHeaders
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationOverviewSilentReloadTest {

    private val general = ChannelChat(id = 1, name = "general", isCourseWide = true)
    private val random = ChannelChat(id = 2, name = "random")

    private var fixture: Fixture? = null

    @After
    fun tearDown() {
        fixture?.viewModel?.viewModelScope?.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `the first connect does not reload the conversations`() = runTest {
        val fixture = createFixture(this)

        fixture.websocket.emit(WebsocketConnectionState.WithSession(true))
        advanceUntilIdle()

        assertEquals(1, fixture.conversationService.loads)
    }

    @Test
    fun `each reconnect reloads the conversations once`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()

        fixture.conversationService.response = NetworkResponse.Response(listOf(general, random))
        fixture.reconnect()

        assertEquals(2, fixture.conversationService.loads)
        assertEquals(listOf("general", "random"), fixture.shownNames())

        fixture.reconnect()

        assertEquals(3, fixture.conversationService.loads)
    }

    @Test
    fun `returning to the foreground reloads the conversations`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()

        fixture.conversationService.response = NetworkResponse.Response(listOf(general, random))
        fixture.foreground.value = false
        advanceUntilIdle()
        assertEquals(1, fixture.conversationService.loads)

        fixture.foreground.value = true
        advanceUntilIdle()

        assertEquals(2, fixture.conversationService.loads)
        assertEquals(listOf("general", "random"), fixture.shownNames())
    }

    @Test
    fun `a failed silent reload keeps the conversations and keeps applying live updates`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()

        fixture.conversationService.response = NetworkResponse.Failure(RuntimeException("offline"))
        fixture.reconnect()

        assertTrue(fixture.conversationService.loads > 1)
        assertEquals(listOf("general"), fixture.shownNames())

        fixture.websocket.conversationUpdates.emit(
            ConversationWebsocketDto(general.copy(name = "renamed"), MetisCrudAction.UPDATE)
        )
        runCurrent()

        assertEquals(listOf("renamed"), fixture.shownNames())
    }

    @Test
    fun `an update that arrives during a silent reload is not lost`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()

        val gate = CompletableDeferred<Unit>()
        fixture.conversationService.gate = gate
        fixture.reconnect()
        assertEquals(2, fixture.conversationService.loads)

        fixture.websocket.conversationUpdates.emit(
            ConversationWebsocketDto(random, MetisCrudAction.CREATE)
        )
        runCurrent()

        assertEquals(listOf("general", "random"), fixture.shownNames())

        fixture.conversationService.response = NetworkResponse.Failure(RuntimeException("offline"))
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("general", "random"), fixture.shownNames())
    }

    @Test
    fun `the unresolved filter keeps its channels during a silent reload`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()
        fixture.showUnresolved()

        val gate = CompletableDeferred<Unit>()
        fixture.unresolvedChannels.gate = gate
        fixture.conversationService.response = NetworkResponse.Response(listOf(general, random))
        fixture.reconnect()

        assertEquals(2, fixture.unresolvedChannels.loads)
        assertEquals(listOf("general"), fixture.shownNames())

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("general"), fixture.shownNames())
    }

    @Test
    fun `an explicit reload still reloads the unresolved channels from scratch`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()
        fixture.showUnresolved()

        val conversationsGate = CompletableDeferred<Unit>()
        fixture.conversationService.gate = conversationsGate
        val gate = CompletableDeferred<Unit>()
        fixture.unresolvedChannels.gate = gate
        fixture.viewModel.onRequestReload()
        advanceUntilIdle()
        conversationsGate.complete(Unit)
        advanceUntilIdle()

        assertEquals(2, fixture.unresolvedChannels.loads)
        assertEquals(emptyList(), fixture.shownNames())

        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("general"), fixture.shownNames())
    }

    @Test
    fun `a session that ends at once still counts as one reconnect`() = runTest {
        val fixture = createFixture(this)

        fixture.websocket.emit(WebsocketConnectionState.WithSession(true))
        fixture.websocket.emit(WebsocketConnectionState.WithSession(false))
        fixture.websocket.emit(WebsocketConnectionState.WithSession(true))
        advanceUntilIdle()

        assertEquals(2, fixture.conversationService.loads)
    }

    @Test
    fun `an unchanged response still reloads the unresolved channels`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()
        fixture.showUnresolved()

        fixture.unresolvedChannels.response = NetworkResponse.Response(emptyList())
        fixture.reconnect()

        assertEquals(2, fixture.unresolvedChannels.loads)
        assertEquals(emptyList(), fixture.shownNames())
    }

    @Test
    fun `a fast explicit reload whose loading is never observed is still treated as explicit`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()
        fixture.showUnresolved()

        val gate = CompletableDeferred<Unit>()
        fixture.unresolvedChannels.gate = gate
        fixture.conversationService.response = NetworkResponse.Response(listOf(general, random))
        fixture.viewModel.onRequestReload()
        advanceUntilIdle()

        assertEquals(2, fixture.unresolvedChannels.loads)
        assertEquals(emptyList(), fixture.shownNames())
    }

    @Test
    fun `an older request does not overwrite the result of a newer reload`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()

        fixture.conversationService.holdCalls = true
        fixture.viewModel.onRequestReload()
        advanceUntilIdle()
        fixture.reconnect()
        assertEquals(2, fixture.conversationService.heldCalls.size)

        fixture.conversationService.heldCalls[1].complete(NetworkResponse.Response(listOf(general, random)))
        advanceUntilIdle()
        fixture.conversationService.heldCalls[0].complete(NetworkResponse.Response(listOf(general)))
        advanceUntilIdle()

        assertEquals(listOf("general", "random"), fixture.shownNames())
    }

    @Test
    fun `a failed load of the unresolved channels during a silent reload keeps the channels`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()
        fixture.showUnresolved()

        fixture.unresolvedChannels.response = NetworkResponse.Failure(RuntimeException("offline"))
        fixture.conversationService.response = NetworkResponse.Response(listOf(general, random))
        fixture.reconnect()

        assertTrue(fixture.unresolvedChannels.loads > 1)
        assertEquals(listOf("general"), fixture.shownNames())
    }

    @Test
    fun `clearing the view model cancels a running reload and stops reloading`() = runTest {
        val fixture = createFixture(this)
        fixture.connect()

        fixture.conversationService.holdCalls = true
        fixture.reconnect()
        assertEquals(2, fixture.conversationService.loads)

        fixture.viewModel.viewModelScope.cancel()
        runCurrent()
        assertEquals(1, fixture.conversationService.cancelledCalls)

        fixture.reconnect()
        fixture.foreground.value = false
        advanceUntilIdle()
        fixture.foreground.value = true
        advanceUntilIdle()

        assertEquals(2, fixture.conversationService.loads)
    }

    @Test
    fun `a reconnect during the first load keeps its loading and error states`() = runTest {
        val fixture = createFixture(this, holdFirstLoad = true)
        fixture.connect()

        fixture.reconnect()

        assertEquals(1, fixture.conversationService.cancelledCalls)
        assertTrue(fixture.viewModel.conversations.value is DataState.Loading)

        fixture.conversationService.holdCalls = false
        fixture.conversationService.response = NetworkResponse.Failure(RuntimeException("offline"))
        fixture.conversationService.heldCalls[1].complete(NetworkResponse.Failure(RuntimeException("offline")))
        advanceUntilIdle()

        assertTrue(fixture.viewModel.conversations.value is DataState.Failure)

        fixture.conversationService.response = NetworkResponse.Response(listOf(general, random))
        fixture.reconnect()

        assertEquals(listOf("general", "random"), fixture.shownNames())
    }

    @Test
    fun `returning to the foreground after a failed first load shows loading and the error again`() = runTest {
        val fixture = createFixture(this, firstResponse = NetworkResponse.Failure(RuntimeException("offline")))
        assertTrue(fixture.viewModel.conversations.value is DataState.Failure)

        val gate = CompletableDeferred<Unit>()
        fixture.conversationService.gate = gate
        fixture.foreground.value = false
        advanceUntilIdle()
        fixture.foreground.value = true
        advanceUntilIdle()

        assertTrue(fixture.viewModel.conversations.value is DataState.Loading)

        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(fixture.viewModel.conversations.value is DataState.Failure)
    }

    private fun createFixture(
        scope: TestScope,
        holdFirstLoad: Boolean = false,
        firstResponse: NetworkResponse<List<Conversation>> = NetworkResponse.Response(listOf(general))
    ): Fixture {
        val created = Fixture(scope, initialConversations = listOf(general))
        created.conversationService.holdCalls = holdFirstLoad
        created.conversationService.response = firstResponse
        fixture = created
        scope.advanceUntilIdle()
        return created
    }

    private class Fixture(private val scope: TestScope, initialConversations: List<Conversation>) {
        val websocket = FakeWebsocketProvider()
        val foreground = MutableStateFlow(true)
        val conversationService = FakeConversationLoads(NetworkResponse.Response(initialConversations))
        val unresolvedChannels = FakeUnresolvedLoads(NetworkResponse.Response(initialConversations))
        val viewModel: ConversationOverviewViewModel

        init {
            val dispatcher = StandardTestDispatcher(scope.testScheduler)
            Dispatchers.setMain(dispatcher)

            val service = mockk<ConversationService>(relaxed = true)
            coEvery { service.getConversations(any(), any(), any()) } coAnswers { conversationService.load() }

            viewModel = ConversationOverviewViewModel(
                currentActivityListener = null,
                courseId = 1,
                conversationService = service,
                channelService = mockk<ChannelService>(relaxed = true) {
                    coEvery { getUnresolvedChannels(any()) } coAnswers { unresolvedChannels.load() }
                },
                serverConfigurationService = mockk<ServerConfigurationService> {
                    every { serverUrl } returns flowOf("https://artemis.example/")
                },
                accountService = mockk<AccountService> {
                    every { authenticationData } returns flowOf(
                        AccountService.AuthenticationData.LoggedIn("token", "user")
                    )
                },
                conversationPreferenceService = mockk<ConversationPreferenceService> {
                    every { getPreferences(any(), any()) } returns flowOf(
                        ConversationPreferenceService.Preferences(emptyMap())
                    )
                },
                conversationNotificationRemover = mockk(relaxed = true),
                websocketProvider = websocket,
                networkStatusProvider = mockk<NetworkStatusProvider> {
                    every { currentNetworkStatus } returns flowOf(NetworkStatusProvider.NetworkStatus.Internet)
                },
                appForegroundProvider = object : AppForegroundProvider {
                    override val isInForeground: Flow<Boolean> = foreground
                },
                // Only tutors and above get the unresolved filter
                accountDataService = AccountDataServiceStub(
                    Account(id = 7, authorities = listOf(AccountAuthority.ROLE_ADMIN))
                ),
                courseService = mockk(relaxed = true) {
                    every { onArtemisContextChanged } returns emptyFlow()
                },
                coroutineContext = dispatcher
            )
        }

        fun connect() {
            websocket.emit(WebsocketConnectionState.WithSession(true))
            scope.advanceUntilIdle()
        }

        fun reconnect() {
            websocket.emit(WebsocketConnectionState.WithSession(false))
            scope.advanceUntilIdle()
            websocket.emit(WebsocketConnectionState.WithSession(true))
            scope.advanceUntilIdle()
        }

        fun showUnresolved() {
            viewModel.onUpdateFilter(ConversationOverviewUtils.ConversationFilter.Unresolved)
            scope.advanceUntilIdle()
        }

        fun shownNames(): List<String> {
            val state = viewModel.conversations.value
            check(state is DataState.Success) { "Expected shown conversations, got $state" }
            return state.data.conversations.map { (it as ChannelChat).name }.sorted()
        }
    }

    private class FakeConversationLoads(var response: NetworkResponse<List<Conversation>>) {
        var loads = 0
        var gate: CompletableDeferred<Unit>? = null
        var holdCalls = false
        val heldCalls = mutableListOf<CompletableDeferred<NetworkResponse<List<Conversation>>>>()
        var cancelledCalls = 0

        suspend fun load(): NetworkResponse<List<Conversation>> {
            loads++
            try {
                if (holdCalls) {
                    val call = CompletableDeferred<NetworkResponse<List<Conversation>>>()
                    heldCalls += call
                    return call.await()
                }
                gate?.await()
                return response
            } catch (e: CancellationException) {
                cancelledCalls++
                throw e
            }
        }
    }

    private class FakeUnresolvedLoads(var response: NetworkResponse<List<Conversation>>) {
        var loads = 0
        var gate: CompletableDeferred<Unit>? = null

        suspend fun load(): NetworkResponse<List<Conversation>> {
            loads++
            gate?.await()
            return response
        }
    }

    private class FakeWebsocketProvider : WebsocketProvider {
        private val state = MutableSharedFlow<WebsocketConnectionState>(replay = 1, extraBufferCapacity = 16)
        val conversationUpdates = MutableSharedFlow<ConversationWebsocketDto>()

        override val connectionState: Flow<WebsocketConnectionState> = state
        override val isConnected: Flow<Boolean> = state.map { it.isConnected }

        init {
            emit(WebsocketConnectionState.Empty)
        }

        fun emit(connectionState: WebsocketConnectionState) {
            check(state.tryEmit(connectionState))
        }

        override fun <T : Any> subscribe(
            topic: String,
            deserializer: DeserializationStrategy<T>
        ): Flow<WebsocketProvider.WebsocketData<T>> = emptyFlow()

        @Suppress("UNCHECKED_CAST")
        override fun <T : Any> subscribeMessage(
            topic: String,
            deserializer: DeserializationStrategy<T>
        ): Flow<T> =
            if (deserializer.descriptor.serialName == ConversationWebsocketDto.serializer().descriptor.serialName) {
                conversationUpdates as Flow<T>
            } else {
                emptyFlow()
            }

        override suspend fun <T> convertAndSend(
            headers: StompSendHeaders,
            body: T,
            serializer: SerializationStrategy<T>
        ): StompReceipt? = null

        override fun requestTryReconnect() = Unit
    }
}
