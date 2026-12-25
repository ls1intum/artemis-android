package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.device.test.AppForegroundProviderStub
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisPostDTO
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import androidx.lifecycle.viewModelScope
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.advanceUntilIdle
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

/**
 * The server never counts a user's own message as unread for that user, so the overview must not either.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationOverviewUnreadCountTest {

    private companion object {
        const val COURSE_ID = 1L
        const val CONVERSATION_ID = 2L
        const val CLIENT_ID = 10L
        const val OTHER_USER_ID = 11L
    }

    private var currentFixture: Fixture? = null

    @After
    fun tearDown() {
        currentFixture?.viewModel?.viewModelScope?.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `own new message does not raise the unread count`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }

        fixture.receiveNewMessage(author = User(id = CLIENT_ID))

        assertEquals(0L, fixture.unreadCount())
    }

    @Test
    fun `new message of another user raises the unread count`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }

        fixture.receiveNewMessage(author = User(id = OTHER_USER_ID))

        assertEquals(1L, fixture.unreadCount())
    }

    @Test
    fun `new message without author raises the unread count`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }

        fixture.receiveNewMessage(author = null)

        assertEquals(1L, fixture.unreadCount())
    }

    private class Fixture(private val scope: TestScope) {
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)

        private val postUpdates = MutableSharedFlow<MetisPostDTO>()

        private val conversationService: ConversationService = mockk {
            coEvery { getConversations(COURSE_ID, any(), any()) } returns NetworkResponse.Response(
                listOf(OneToOneChat(id = CONVERSATION_ID))
            )
        }

        private val serverConfigurationService: ServerConfigurationService = mockk {
            every { serverUrl } returns flowOf("https://artemis.example")
        }

        private val accountService: AccountService = mockk {
            every { authenticationData } returns flowOf(
                AccountService.AuthenticationData.LoggedIn("token", "user")
            )
        }

        private val courseService: CourseService = mockk {
            every { onArtemisContextChanged } returns emptyFlow<ArtemisContext.LoggedIn>()
        }

        private val conversationPreferenceService = object : ConversationPreferenceService {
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
        }

        private val websocketProvider = object : WebsocketProvider {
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
            ): Flow<T> =
                if (topic == WebsocketTopic.getNormalConversationUpdateTopic(CLIENT_ID)) {
                    postUpdates as Flow<T>
                } else {
                    emptyFlow()
                }

            override fun requestTryReconnect() = Unit

            override suspend fun <T> convertAndSend(
                headers: StompSendHeaders,
                body: T,
                serializer: SerializationStrategy<T>
            ): StompReceipt? = null
        }

        val viewModel: ConversationOverviewViewModel

        init {
            Dispatchers.setMain(dispatcher)
            viewModel = ConversationOverviewViewModel(
                currentActivityListener = null,
                courseId = COURSE_ID,
                conversationService = conversationService,
                channelService = ChannelServiceStub,
                serverConfigurationService = serverConfigurationService,
                accountService = accountService,
                conversationPreferenceService = conversationPreferenceService,
                conversationNotificationRemover = object : ConversationNotificationRemover {
                    override suspend fun removeConversationNotifications(courseId: Long, conversationId: Long) = Unit
                },
                websocketProvider = websocketProvider,
                networkStatusProvider = NetworkStatusProviderStub(),
                appForegroundProvider = AppForegroundProviderStub(),
                accountDataService = AccountDataServiceStub(Account(id = CLIENT_ID)),
                courseService = courseService,
                coroutineContext = dispatcher
            )
            scope.advanceUntilIdle()
        }

        suspend fun receiveNewMessage(author: User?) {
            postUpdates.emit(
                MetisPostDTO(
                    post = StandalonePost(
                        id = 100L,
                        author = author,
                        conversation = OneToOneChat(id = CONVERSATION_ID)
                    ),
                    action = MetisCrudAction.CREATE
                )
            )
            scope.advanceUntilIdle()
        }

        fun unreadCount(): Long? =
            viewModel.conversations.value.orNull()
                ?.conversations
                ?.single { it.id == CONVERSATION_ID }
                ?.unreadMessagesCount
    }
}
