package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.device.test.AppForegroundProviderStub
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.MarkAsUnreadError
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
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
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationOverviewMarkAsUnreadTest {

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
    fun `marks the newest message of someone else and skips newer own messages`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        // Given in ascending order on purpose: the newest message is chosen by date, not by position.
        fixture.givenMessages(
            message(id = 21L, authorId = OTHER_USER_ID, epochSeconds = 100),
            message(id = 22L, authorId = OTHER_USER_ID, epochSeconds = 200),
            message(id = 23L, authorId = CLIENT_ID, epochSeconds = 300)
        )

        val result = fixture.markAsUnread()

        assertTrue(result)
        coVerify(exactly = 1) { fixture.conversationService.markMessageAsUnread(COURSE_ID, CONVERSATION_ID, 22L, any(), any()) }
        coVerify(exactly = 1) { fixture.conversationService.getNewestMessages(COURSE_ID, CONVERSATION_ID, 50, any(), any()) }
        assertNull(fixture.viewModel.markAsUnreadError.value)
    }

    @Test
    fun `marks the conversation as read before it marks a message as unread`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        fixture.givenMessages(message(id = 21L, authorId = OTHER_USER_ID, epochSeconds = 100))
        coEvery { fixture.conversationService.markConversationAsRead(any(), any(), any(), any()) } returns
                NetworkResponse.Failure(RuntimeException("500"))

        assertTrue(fixture.markAsUnread())

        coVerifyOrder {
            fixture.conversationService.markConversationAsRead(COURSE_ID, CONVERSATION_ID, any(), any())
            fixture.conversationService.markMessageAsUnread(COURSE_ID, CONVERSATION_ID, 21L, any(), any())
        }
        assertNull(fixture.viewModel.markAsUnreadError.value)
    }

    @Test
    fun `reloads the conversations after marking a message as unread`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        fixture.givenMessages(message(id = 21L, authorId = OTHER_USER_ID, epochSeconds = 100))
        val loadsBefore = fixture.conversationLoads

        fixture.markAsUnread()

        assertTrue(fixture.conversationLoads > loadsBefore)
    }

    @Test
    fun `shows an error and sends nothing when only own messages exist`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        fixture.givenMessages(message(id = 23L, authorId = CLIENT_ID, epochSeconds = 300))
        val loadsBefore = fixture.conversationLoads

        val result = fixture.markAsUnread()

        assertFalse(result)
        coVerify(exactly = 0) { fixture.conversationService.markMessageAsUnread(any(), any(), any(), any(), any()) }
        assertEquals(MarkAsUnreadError.NoMessageOfOthers, fixture.viewModel.markAsUnreadError.value)
        assertEquals(loadsBefore, fixture.conversationLoads)

        fixture.viewModel.dismissMarkAsUnreadError()
        assertNull(fixture.viewModel.markAsUnreadError.value)
    }

    @Test
    fun `a message without an author is not marked`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        fixture.givenMessages(
            message(id = 21L, authorId = OTHER_USER_ID, epochSeconds = 100),
            StandalonePost(id = 22L, author = null, creationDate = Instant.fromEpochSeconds(200))
        )

        assertTrue(fixture.markAsUnread())

        coVerify(exactly = 1) { fixture.conversationService.markMessageAsUnread(COURSE_ID, CONVERSATION_ID, 21L, any(), any()) }
    }

    @Test
    fun `shows an error when marking the message fails`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        fixture.givenMessages(message(id = 21L, authorId = OTHER_USER_ID, epochSeconds = 100))
        coEvery { fixture.conversationService.markMessageAsUnread(any(), any(), any(), any(), any()) } returns
                NetworkResponse.Failure(RuntimeException("400"))

        val result = fixture.markAsUnread()

        assertFalse(result)
        assertEquals(MarkAsUnreadError.RequestFailed, fixture.viewModel.markAsUnreadError.value)
    }

    @Test
    fun `shows an error when the messages cannot be loaded`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        coEvery { fixture.conversationService.getNewestMessages(any(), any(), any(), any(), any()) } returns
                NetworkResponse.Failure(RuntimeException("offline"))

        val result = fixture.markAsUnread()

        assertFalse(result)
        coVerify(exactly = 0) { fixture.conversationService.markMessageAsUnread(any(), any(), any(), any(), any()) }
        assertEquals(MarkAsUnreadError.RequestFailed, fixture.viewModel.markAsUnreadError.value)
    }

    @Test
    fun `shows an error and releases the guard when the account cannot be loaded`() = runTest {
        val failingAccountDataService = mockk<AccountDataService> {
            every { onArtemisContextChanged } returns flowOf<ArtemisContext.LoggedIn>(
                ArtemisContextImpl.LoggedIn("serverUrl", "authToken", "login")
            )
            coEvery { getAccountData() } returns NetworkResponse.Failure(RuntimeException("500"))
        }
        val fixture = Fixture(this, failingAccountDataService).also { currentFixture = it }
        fixture.givenMessages(message(id = 21L, authorId = OTHER_USER_ID, epochSeconds = 100))

        assertFalse(fixture.markAsUnread())
        assertEquals(MarkAsUnreadError.RequestFailed, fixture.viewModel.markAsUnreadError.value)
        coVerify(exactly = 0) { fixture.conversationService.markMessageAsUnread(any(), any(), any(), any(), any()) }

        // The guard is released, so a later attempt runs again.
        assertFalse(fixture.markAsUnread())
        coVerify(exactly = 2) { fixture.conversationService.getNewestMessages(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `a second call while the first one runs does nothing`() = runTest {
        val fixture = Fixture(this).also { currentFixture = it }
        val gate = CompletableDeferred<Unit>()
        coEvery { fixture.conversationService.getNewestMessages(any(), any(), any(), any(), any()) } coAnswers {
            gate.await()
            NetworkResponse.Response(listOf(message(id = 21L, authorId = OTHER_USER_ID, epochSeconds = 100)))
        }

        val first = fixture.viewModel.markConversationAsUnread(CONVERSATION_ID)
        advanceUntilIdle()
        val second = fixture.viewModel.markConversationAsUnread(CONVERSATION_ID)
        advanceUntilIdle()

        assertTrue(second.isCompleted)
        assertFalse(second.await())

        gate.complete(Unit)
        advanceUntilIdle()

        assertTrue(first.await())
        coVerify(exactly = 1) { fixture.conversationService.getNewestMessages(any(), any(), any(), any(), any()) }
        coVerify(exactly = 1) { fixture.conversationService.markMessageAsUnread(any(), any(), any(), any(), any()) }
    }

    private fun message(id: Long, authorId: Long, epochSeconds: Long) = StandalonePost(
        id = id,
        author = User(id = authorId),
        creationDate = Instant.fromEpochSeconds(epochSeconds)
    )

    private class Fixture(
        private val scope: TestScope,
        accountDataService: AccountDataService = AccountDataServiceStub(Account(id = CLIENT_ID))
    ) {
        private val dispatcher = StandardTestDispatcher(scope.testScheduler)

        var conversationLoads = 0
            private set

        val conversationService: ConversationService = mockk {
            coEvery { getConversations(COURSE_ID, any(), any()) } answers {
                conversationLoads++
                NetworkResponse.Response(
                    listOf(
                        ChannelChat(
                            id = CONVERSATION_ID,
                            name = "general",
                            lastMessageDate = Instant.fromEpochSeconds(100)
                        )
                    )
                )
            }
            coEvery { markConversationAsRead(any(), any(), any(), any()) } returns NetworkResponse.Response(true)
            coEvery { markMessageAsUnread(any(), any(), any(), any(), any()) } returns NetworkResponse.Response(true)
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

            override fun <T : Any> subscribeMessage(
                topic: String,
                deserializer: DeserializationStrategy<T>
            ): Flow<T> = emptyFlow()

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
                conversationNotificationRemover = mockk(relaxed = true),
                websocketProvider = websocketProvider,
                networkStatusProvider = NetworkStatusProviderStub(),
                appForegroundProvider = AppForegroundProviderStub(),
                accountDataService = accountDataService,
                courseService = courseService,
                coroutineContext = dispatcher
            )
            scope.advanceUntilIdle()
        }

        fun givenMessages(vararg messages: StandalonePost) {
            coEvery { conversationService.getNewestMessages(any(), any(), any(), any(), any()) } returns
                    NetworkResponse.Response(messages.toList())
        }

        suspend fun markAsUnread(): Boolean {
            val result = viewModel.markConversationAsUnread(CONVERSATION_ID)
            scope.advanceUntilIdle()
            return result.await()
        }
    }
}
