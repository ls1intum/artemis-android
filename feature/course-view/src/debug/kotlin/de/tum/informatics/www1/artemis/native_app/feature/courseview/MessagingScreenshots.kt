package de.tum.informatics.www1.artemis.native_app.feature.courseview

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import de.tum.informatics.www1.artemis.native_app.core.data.CourseServiceFake
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationServiceStub
import de.tum.informatics.www1.artemis.native_app.core.ui.PlayStoreScreenshots
import de.tum.informatics.www1.artemis.native_app.core.ui.ScreenshotData
import de.tum.informatics.www1.artemis.native_app.core.ui.ScreenshotFrame
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProviderStub
import de.tum.informatics.www1.artemis.native_app.device.test.AppForegroundProviderStub
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.CourseScaffold
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.CourseTab
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.service.impl.EmojiServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.MetisModificationFailure
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.ConversationChatListScreen
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.DataStatus
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.MetisChatList
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.PostsDataState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.ForwardMessageUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActionFlags
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.InitialReplyTextProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.MetisReplyHandlerInputActions
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl.ChannelServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewBody
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationsOverviewSection
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ConversationServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisFilter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf

@SuppressLint("ViewModelConstructorInComposable")
@PlayStoreScreenshots
@Composable
fun `Metis - Conversation Overview`() {
    val course = ScreenshotData.course1

    val viewModel = ConversationOverviewViewModel(
        currentActivityListener = null,
        courseId = 0L,
        conversationService = ConversationServiceStub(
            conversations = ScreenshotCommunicationData.conversations,
        ),
        channelService = ChannelServiceStub,
        serverConfigurationService = ServerConfigurationServiceStub(),
        accountService = AccountServiceStub(),
        conversationPreferenceService = object : ConversationPreferenceService {
            override fun getPreferences(
                serverUrl: String,
                courseId: Long
            ): Flow<ConversationPreferenceService.Preferences> = flowOf(
                ConversationPreferenceService.Preferences(
                    expandedStateBySection = mapOf(
                        ConversationsOverviewSection.CHANNELS to true,
                        ConversationsOverviewSection.GROUP_CHATS to true,
                        ConversationsOverviewSection.DIRECT_MESSAGES to true,
                    )
                ),
            )

            override suspend fun updatePreferences(
                serverUrl: String,
                courseId: Long,
                preferences: ConversationPreferenceService.Preferences
            ) = Unit
        },
        conversationNotificationRemover = object : ConversationNotificationRemover {
            override suspend fun removeConversationNotifications(courseId: Long, conversationId: Long) = Unit
        },
        websocketProvider = WebsocketProviderStub(),
        networkStatusProvider = NetworkStatusProviderStub(),
        appForegroundProvider = AppForegroundProviderStub(),
        accountDataService = AccountDataServiceStub(),
        courseService = CourseServiceFake(course)
    )

    ScreenshotFrame(title = "Communicate with students and instructors ...") {
        CourseScaffold(
            modifier = Modifier.fillMaxSize(),
            courseDataState = DataState.Success(course),
            serverUrl = "",
            courseId = course.id ?: 0,
            searchConfiguration = CourseSearchConfiguration.Search(
                query = "",
                hint = "Search for a conversation",
                onUpdateQuery = {}
            ),
            isCourseTabSelected = {
                it == CourseTab.Communication
            },
            updateSelectedCourseTab = {},
            onNavigateBack = {},
            onReloadCourse = {},
            collapsingContentState = CollapsingContentState(),
            onNavigateNotificationSection = {},
        ) {
            ConversationOverviewBody(
                modifier = Modifier.fillMaxSize(),
                viewModel = viewModel,
                onNavigateToConversation = {},
                onNavigateToSavedPosts = {},
                onRequestCreatePersonalConversation = {},
                onRequestAddChannel = {},
                onRequestBrowseChannel = {},
                collapsingContentState = CollapsingContentState(),
                canCreateChannel = false
            )
        }
    }
}

@SuppressLint("UnrememberedMutableState")
@PlayStoreScreenshots
@Composable
fun `Metis - Conversation Channel`() {
    val conversation = ScreenshotCommunicationData.conversation

    ScreenshotFrame(title = "... by sending and receiving messages directly from the app") {
        ConversationChatListScreen(
            modifier = Modifier.fillMaxSize(),
            courseId = 0L,
            conversationId = conversation.id,
            clientId = DataState.Success(42L),
            conversationDataState = DataState.Success(conversation),
            query = "",
            filter = MetisFilter.All,
            onUpdateFilter = {},
            onUpdateQuery = {},
            onNavigateBack = {},
            onNavigateToSettings = {},
            conversationDataStatus = DataStatus.UpToDate,
            onRequestSoftReload = {},
            onSidebarToggle = {},
            content = { padding ->
                MetisChatList(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding),
                    initialReplyTextProvider = object : InitialReplyTextProvider {
                        override val newMessageText: Flow<TextFieldValue> = flowOf(
                            TextFieldValue()
                        )

                        override fun updateInitialReplyText(text: TextFieldValue) = Unit
                    },
                    posts = PostsDataState.Loaded.WithList(
                        ScreenshotCommunicationData.posts,
                        PostsDataState.NotLoading
                    ),
                    clientId = 0L,
                    postActionFlags = PostActionFlags(
                        isAbleToPin = true,
                        isAtLeastTutorInCourse = true,
                        hasModerationRights = true
                    ),
                    serverUrl = "",
                    courseId = 0,
                    conversationId = conversation.id,
                    isConversationPrivate = false,
                    forwardMessageUseCase = mockk<ForwardMessageUseCase>(), // This is a only a workaround
                    state = rememberLazyListState(),
                    isReplyEnabled = true,
                    isMarkedAsDeleteList = mutableStateListOf(),
                    actions = MetisReplyHandlerInputActions.empty(),
                    onUndoDeletePost = {},
                    generateLinkPreviews = { _ -> MutableStateFlow(emptyList()) },
                    onRemoveLinkPreview = { _, _, _ -> CompletableDeferred<MetisModificationFailure>() },
                    bottomItem = null,
                    onClickViewPost = {},
                    onRequestRetrySend = {},
                    onFileSelected = { _, _ -> },
                    conversationName = conversation.name,
                    emojiService = EmojiServiceStub,
                )
            }
        )
    }
}

