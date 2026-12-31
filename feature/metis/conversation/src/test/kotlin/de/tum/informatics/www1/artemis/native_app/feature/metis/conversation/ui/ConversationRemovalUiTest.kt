package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingSource
import androidx.paging.PagingState
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.service.EmojiService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.service.impl.EmojiServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.LocalVisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.metistest.VisibleMetisContextManagerMock
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.DeserializationStrategy
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationRemovalUiTest : BaseComposeTest() {

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default)).also { sessions ->
        runBlocking { sessions.login() }
    }

    private val conversationUpdates = MutableSharedFlow<ConversationWebsocketDto>()

    private val conversationViewModel = ConversationViewModel(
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
            every { getStoredPosts(any(), any()) } answers { EmptyPostsPagingSource() }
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
        coroutineContext = testDispatcher
    )

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(context)

        modules(module {
            viewModel { conversationViewModel }
            single<EmojiService> { EmojiServiceStub }
        })
    }

    private var closeCount = 0

    private var removalCount = 0

    @After
    fun tearDown() {
        conversationViewModel.forwardMessageUseCase.viewModelScope.cancel()
        conversationViewModel.viewModelScope.cancel()
    }

    @Test
    fun `test GIVEN the chat list is shown WHEN the user is removed from the conversation THEN the removal is reported`() {
        setupUiAndSettle(threadPostId = null)

        emit(OPEN_CONVERSATION.id, MetisCrudAction.DELETE)

        assertEquals(1, removalCount)
        assertEquals(0, closeCount)
    }

    @Test
    fun `test GIVEN a thread is shown WHEN the user is removed from the conversation THEN the removal is reported`() {
        setupUiAndSettle(threadPostId = StandalonePostId.ServerSideId(42))

        emit(OPEN_CONVERSATION.id, MetisCrudAction.DELETE)

        assertEquals(1, removalCount)
        assertEquals(0, closeCount)
    }

    @Test
    fun `test GIVEN the chat list is shown WHEN the user is removed from another conversation THEN nothing is reported`() {
        setupUiAndSettle(threadPostId = null)

        emit(OTHER_CONVERSATION_ID, MetisCrudAction.DELETE)

        assertEquals(0, removalCount)
        assertEquals(0, closeCount)
    }

    private fun setupUiAndSettle(threadPostId: StandalonePostId?) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalVisibleMetisContextManager provides VisibleMetisContextManagerMock) {
                ConversationScreen(
                    modifier = Modifier.fillMaxSize(),
                    courseId = COURSE_ID,
                    conversationId = OPEN_CONVERSATION.id,
                    threadPostId = threadPostId,
                    onOpenThread = {},
                    onCloseThread = {},
                    onCloseConversation = { closeCount++ },
                    onConversationRemoved = { removalCount++ },
                    onNavigateToSettings = {},
                    onSidebarToggle = {}
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun emit(conversationId: Long, action: MetisCrudAction) {
        runBlockingWithTestTimeout {
            conversationUpdates.emit(ConversationWebsocketDto(ChannelChat(id = conversationId), action))
        }
        composeTestRule.waitForIdle()
    }

    private class EmptyPostsPagingSource : PagingSource<Int, PostPojo>() {
        override fun getRefreshKey(state: PagingState<Int, PostPojo>): Int? = null

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, PostPojo> =
            LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
    }

    private companion object {
        const val COURSE_ID = 1L
        const val CLIENT_ID = 20L
        const val OTHER_CONVERSATION_ID = 3L
        val OPEN_CONVERSATION = ChannelChat(id = 2, name = "open")
    }
}
