package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.service.EmojiService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.service.impl.EmojiServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.TEST_TAG_CAN_CREATE_REPLY
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.LocalVisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.metistest.VisibleMetisContextManagerMock
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/**
 * Opens an empty announcement channel through the real screen and view model, so the test covers which
 * permission the screen passes to the composer and to the empty state.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationAnnouncementChannelUiTest : BaseComposeTest() {

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default)).also { sessions ->
        runBlocking { sessions.login() }
    }

    private val conversationId = 2L

    private var viewModel: ConversationViewModel? = null

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(context)

        modules(module {
            single<EmojiService> { EmojiServiceStub }
        })
    }

    @After
    fun tearDown() {
        viewModel?.let {
            it.forwardMessageUseCase.viewModelScope.cancel()
            it.viewModelScope.cancel()
        }
    }

    @Test
    fun `a student in an empty announcement channel gets no composer and no invitation to write`() {
        setupUiAndSettle(
            ChannelChat(id = conversationId, isAnnouncementChannel = true, isMember = true)
        )

        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty)).assertExists()
        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty_secondary)).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TEST_TAG_CAN_CREATE_REPLY).assertDoesNotExist()
    }

    @Test
    fun `a user with channel moderation rights in an empty announcement channel gets the composer and the invitation`() {
        setupUiAndSettle(
            ChannelChat(
                id = conversationId,
                isAnnouncementChannel = true,
                isMember = true,
                hasChannelModerationRights = true
            )
        )

        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty)).assertExists()
        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty_secondary)).assertExists()
        composeTestRule.onNodeWithTag(TEST_TAG_CAN_CREATE_REPLY).assertExists()
    }

    private fun createViewModel(channel: ChannelChat): ConversationViewModel = ConversationViewModel(
        courseId = 1,
        conversationId = conversationId,
        initialPostId = null,
        websocketProvider = mockk<WebsocketProvider>(relaxed = true) {
            every { connectionState } returns emptyFlow()
            every { isConnected } returns flowOf(true)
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
            coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Response(listOf(channel))
        },
        replyTextStorageService = mockk(relaxed = true),
        courseService = mockk(relaxed = true) { every { onArtemisContextChanged } returns emptyFlow() },
        createPostService = mockk(relaxed = true),
        faqRepository = mockk(relaxed = true),
        accountDataService = AccountDataServiceStub(Account(id = 20)),
        metisService = mockk<MetisService>(relaxed = true) {
            coEvery { getPosts(any(), any(), any(), any(), any()) } returns NetworkResponse.Response(emptyList())
        },
        sessionGate = sessions.gate,
        pendingConversationShares = PendingConversationShares(),
        applicationContext = RuntimeEnvironment.getApplication(),
        coroutineContext = testDispatcher
    )

    private fun setupUiAndSettle(channel: ChannelChat) {
        val viewModel = createViewModel(channel).also { viewModel = it }
        composeTestRule.setContent {
            CompositionLocalProvider(
                LocalArtemisImageProvider provides ArtemisImageProviderStub(),
                LocalVisibleMetisContextManager provides VisibleMetisContextManagerMock
            ) {
                ConversationChatListScreen(
                    modifier = Modifier.fillMaxSize(),
                    viewModel = viewModel,
                    onNavigateBack = {},
                    onNavigateToSettings = {},
                    onClickViewPost = {},
                    onSidebarToggle = {}
                )
            }
        }
        repeat(5) {
            testDispatcher.scheduler.advanceUntilIdle()
            composeTestRule.waitForIdle()
        }
    }

    private class EmptyPostsPagingSource : PagingSource<Int, PostPojo>() {
        override fun getRefreshKey(state: PagingState<Int, PostPojo>): Int? = null

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, PostPojo> =
            LoadResult.Page(data = emptyList(), prevKey = null, nextKey = null)
    }
}
