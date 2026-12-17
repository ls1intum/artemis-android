package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationReadDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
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

    private val conversations = listOf(
        OneToOneChat(id = 1, unreadMessagesCount = 4),
        OneToOneChat(id = 2, unreadMessagesCount = 5),
        OneToOneChat(id = 3, unreadMessagesCount = 6)
    )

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

    private fun createViewModel() = ConversationOverviewViewModel(
        currentActivityListener = null,
        courseId = courseId,
        conversationService = mockk<ConversationService>(relaxed = true) {
            coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Response(conversations)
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
                removedNotifications += courseId to conversationId
            }
        },
        websocketProvider = websocketProvider,
        networkStatusProvider = mockk<NetworkStatusProvider> {
            every { currentNetworkStatus } returns flowOf(NetworkStatusProvider.NetworkStatus.Internet)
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
            if (topic != readTopic) return emptyFlow()
            readSubscriptionCount++
            return readEvents as Flow<T>
        }

        override suspend fun <T> convertAndSend(
            headers: StompSendHeaders,
            body: T,
            serializer: SerializationStrategy<T>
        ): StompReceipt? = null

        override fun requestTryReconnect() = Unit
    }
}
