package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import android.app.Activity
import androidx.lifecycle.ViewModelStore
import de.tum.informatics.www1.artemis.native_app.core.common.CurrentActivityListener
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.AppForegroundProvider
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisPostDTO
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationReadDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContextReporter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisiblePostList
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import org.hildan.krossbow.stomp.StompReceipt
import org.hildan.krossbow.stomp.headers.StompSendHeaders
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationOverviewReadSyncTest {

    private val courseId = 3L
    private val userId = 9L
    private val readTopic = WebsocketTopic.getConversationReadTopic(courseId, userId)

    private val dispatcher = UnconfinedTestDispatcher()
    private val websocketProvider = ReadTopicWebsocketProvider()
    private val removedNotifications = mutableListOf<Pair<Long, Long>>()

    /**
     * While set, the conversation list request is suspended until it is completed.
     */
    private var conversationsRequestGate: CompletableDeferred<Unit>? = null

    /**
     * While set, removing notifications is suspended until it is completed.
     */
    private var notificationRemovalGate: CompletableDeferred<Unit>? = null

    /**
     * While set, marking a conversation as read on the server is suspended until it is completed.
     */
    private var markAsReadGate: CompletableDeferred<Unit>? = null


    private val visibleMetisContexts = MutableStateFlow<List<VisibleMetisContext>>(emptyList())

    private val foreground = MutableStateFlow(true)

    private val conversations = listOf(
        OneToOneChat(id = 1, unreadMessagesCount = 4),
        OneToOneChat(id = 2, unreadMessagesCount = 5),
        OneToOneChat(id = 3, unreadMessagesCount = 6)
    )

    private val markedAsRead = mutableListOf<Long>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `read event sets the unread count of exactly the listed conversations to zero`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()

        websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1, 3)))

        val unreadCounts = viewModel.conversations.value.orThrow().conversations
            .associate { it.id to it.unreadMessagesCount }
        assertEquals(mapOf(1L to 0L, 2L to 5L, 3L to 0L), unreadCounts)
    }

    @Test
    fun `read event removes the notifications of exactly the listed conversations`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()

        websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1, 3)))

        assertEquals(listOf(courseId to 1L, courseId to 3L), removedNotifications)
    }

    @Test
    fun `subscribes to the read topic of the user in the course`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()

        assertEquals(1, websocketProvider.readSubscriptionCount)
    }

    @Test
    fun `read event during the list request is applied to a response with the earlier count`() = runTest(dispatcher) {
        conversationsRequestGate = CompletableDeferred()
        val viewModel = createViewModel()

        websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1)))
        conversationsRequestGate?.complete(Unit)

        assertEquals(mapOf(1L to 0L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
    }

    @Test
    fun `message after a read event during the list request still counts as unread`() = runTest(dispatcher) {
        conversationsRequestGate = CompletableDeferred()
        val viewModel = createViewModel()

        websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1)))
        websocketProvider.postEvents.emit(newMessage(conversationId = 1))
        conversationsRequestGate?.complete(Unit)

        assertEquals(mapOf(1L to 1L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
    }

    @Test
    fun `message during a slow notification removal still counts after the list loads`() = runTest(dispatcher) {
        conversationsRequestGate = CompletableDeferred()
        notificationRemovalGate = CompletableDeferred()
        val viewModel = createViewModel()

        launch { websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1))) }
        launch { websocketProvider.postEvents.emit(newMessage(conversationId = 1)) }
        conversationsRequestGate?.complete(Unit)
        notificationRemovalGate?.complete(Unit)

        assertEquals(mapOf(1L to 1L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
        assertEquals(listOf(courseId to 1L), removedNotifications)
    }

    @Test
    fun `updates waiting to be reduced are not lost when a reload starts`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()

        // The first message in the visible conversation 3 holds up the updates while it is marked as read.
        visibleMetisContexts.value = listOf(VisiblePostList(MetisContext.Conversation(courseId, 3)))
        markAsReadGate = CompletableDeferred()
        launch { websocketProvider.postEvents.emit(newMessage(conversationId = 3)) }
        launch { websocketProvider.postEvents.emit(newMessage(conversationId = 3)) }

        conversationsRequestGate = CompletableDeferred()
        viewModel.onRequestReload()
        markAsReadGate?.complete(Unit)
        conversationsRequestGate?.complete(Unit)
        viewModel.conversations.filterSuccess().first()

        // Both messages were seen in the open conversation, so both mark it as read.
        assertEquals(listOf(3L, 3L), markedAsRead)
    }

    @Test
    fun `read event during a silent reload is applied to a response with the earlier count`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()
        startSilentReload()

        websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1)))
        assertEquals(mapOf(1L to 0L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
        conversationsRequestGate?.complete(Unit)

        assertEquals(mapOf(1L to 0L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
    }

    @Test
    fun `message after a read event during a silent reload still counts as unread`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()
        startSilentReload()

        websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1)))
        websocketProvider.postEvents.emit(newMessage(conversationId = 1))
        conversationsRequestGate?.complete(Unit)

        assertEquals(mapOf(1L to 1L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
    }

    @Test
    fun `read event before a silent reload does not change its response`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()

        websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1)))
        startSilentReload()
        conversationsRequestGate?.complete(Unit)

        // The response was created after the read event, so its four messages are new.
        assertEquals(mapOf(1L to 4L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
    }

    @Test
    fun `read event during a silent reload does not change the response of a later explicit reload`() =
        runTest(dispatcher) {
            val viewModel = createViewModel()
            viewModel.conversations.filterSuccess().first()
            startSilentReload()
            websocketProvider.readEvents.emit(ConversationReadDto(conversationIds = listOf(1)))

            // E.g. after the user marked the conversation as unread again.
            viewModel.onRequestReload()
            conversationsRequestGate?.complete(Unit)

            assertEquals(mapOf(1L to 4L, 2L to 5L, 3L to 6L), viewModel.awaitUnreadCounts())
        }

    /**
     * Returns to the foreground and leaves the list request open until [conversationsRequestGate] is completed.
     */
    private fun startSilentReload() {
        conversationsRequestGate = CompletableDeferred()
        foreground.value = false
        foreground.value = true
    }

    @Test
    fun `read topic subscription ends when the view model is cleared`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.conversations.filterSuccess().first()
        assertEquals(1, websocketProvider.readEvents.subscriptionCount.value)

        val viewModelStore = ViewModelStore()
        viewModelStore.put("overview", viewModel)
        viewModelStore.clear()

        assertEquals(0, websocketProvider.readEvents.subscriptionCount.value)
    }

    private suspend fun ConversationOverviewViewModel.awaitUnreadCounts(): Map<Long, Long?> =
        conversations.filterSuccess().first().conversations.associate { it.id to it.unreadMessagesCount }

    private fun newMessage(conversationId: Long) = MetisPostDTO(
        post = StandalonePost(id = 100, conversation = OneToOneChat(id = conversationId)),
        action = MetisCrudAction.CREATE
    )

    private fun createViewModel() = ConversationOverviewViewModel(
        currentActivityListener = mockk<CurrentActivityListener> {
            every { currentActivity } returns MutableStateFlow(ReportingActivity(visibleMetisContexts))
        },
        courseId = courseId,
        conversationService = mockk<ConversationService>(relaxed = true) {
            coEvery { getConversations(any(), any(), any()) } coAnswers {
                conversationsRequestGate?.await()
                NetworkResponse.Response(conversations)
            }
            coEvery { markConversationAsRead(any(), any(), any(), any()) } coAnswers {
                markAsReadGate?.await()
                markedAsRead += secondArg<Long>()
                NetworkResponse.Response(true)
            }
        },
        channelService = ChannelServiceStub,
        serverConfigurationService = mockk<ServerConfigurationService> {
            every { serverUrl } returns flowOf("https://artemis.example")
        },
        accountService = mockk<AccountService> {
            every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("token", "user"))
        },
        conversationPreferenceService = object : ConversationPreferenceService {
            override fun getPreferences(
                serverUrl: String,
                courseId: Long
            ): Flow<ConversationPreferenceService.Preferences> =
                flowOf(ConversationPreferenceService.Preferences(emptyMap()))

            override suspend fun updatePreferences(
                serverUrl: String,
                courseId: Long,
                preferences: ConversationPreferenceService.Preferences
            ) = Unit
        },
        conversationNotificationRemover = object : ConversationNotificationRemover {
            override suspend fun removeConversationNotifications(courseId: Long, conversationId: Long) {
                notificationRemovalGate?.await()
                removedNotifications += courseId to conversationId
            }
        },
        websocketProvider = websocketProvider,
        networkStatusProvider = mockk<NetworkStatusProvider> {
            every { currentNetworkStatus } returns flowOf(NetworkStatusProvider.NetworkStatus.Internet)
        },
        appForegroundProvider = object : AppForegroundProvider {
            override val isInForeground: Flow<Boolean> = foreground
        },
        accountDataService = AccountDataServiceStub(Account(id = userId)),
        courseService = mockk<CourseService>(relaxed = true) {
            every { onArtemisContextChanged } returns emptyFlow()
            coEvery { getCourseWithContent(any()) } returns NetworkResponse.Response(Course(id = courseId))
        },
        coroutineContext = dispatcher
    )

    private inner class ReadTopicWebsocketProvider : WebsocketProvider {
        val readEvents = MutableSharedFlow<ConversationReadDto>()
        val postEvents = MutableSharedFlow<MetisPostDTO>()
        var readSubscriptionCount = 0

        override val connectionState: Flow<WebsocketProvider.WebsocketConnectionState> =
            flowOf(WebsocketProvider.WebsocketConnectionState.WithSession(true))
        override val isConnected: Flow<Boolean> = flowOf(true)

        override fun <T : Any> subscribe(
            topic: String,
            deserializer: DeserializationStrategy<T>
        ): Flow<WebsocketProvider.WebsocketData<T>> = emptyFlow()

        @Suppress("UNCHECKED_CAST")
        override fun <T : Any> subscribeMessage(
            topic: String,
            deserializer: DeserializationStrategy<T>
        ): Flow<T> {
            return when (topic) {
                readTopic -> {
                    readSubscriptionCount++
                    readEvents as Flow<T>
                }

                WebsocketTopic.getCourseWideConversationUpdateTopic(courseId) -> postEvents as Flow<T>
                else -> emptyFlow()
            }
        }

        override suspend fun <T> convertAndSend(
            headers: StompSendHeaders,
            body: T,
            serializer: SerializationStrategy<T>
        ): StompReceipt? = null

        override fun requestTryReconnect() = Unit
    }

    private class ReportingActivity(
        override val visibleMetisContexts: StateFlow<List<VisibleMetisContext>>
    ) : Activity(), VisibleMetisContextReporter
}
