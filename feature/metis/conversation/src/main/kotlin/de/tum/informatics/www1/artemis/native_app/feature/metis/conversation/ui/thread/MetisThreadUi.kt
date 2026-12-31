package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.thread

import android.content.Context
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SpeakerNotesOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.isSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.defaultFailureImageVector
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.LocalMarkdownImagePreviewsEnabled
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.ProvideMarkwon
import de.tum.informatics.www1.artemis.native_app.core.ui.share.LocalShareNotice
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.service.EmojiService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.ui.ProvideEmojis
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.MetisModificationFailure
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.PostUnavailableException
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.model.LinkPreview
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.ChatListItem
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.ConversationViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.MetisPostListHandler
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.testTagForPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.DisplayPostOrder
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.PostItemViewJoinedType
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.PostWithBottomSheet
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.determinePostItemViewJoinedType
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.ForwardMessageUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActionBar
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActionFlags
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActions
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.rememberPostActions
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.shouldDisplayHeader
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.InitialReplyTextProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.MetisReplyHandler
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.MetisReplyHandlerInputActions
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.ReplyTextField
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.isPrivate
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.isReplyEnabled
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.rememberMessageShare
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.shareNoticeOfConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.util.rememberDerivedConversationName
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IAnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IBasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IStandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.AnswerPostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.ReportVisibleMetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleStandalonePostDetails
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.StateFlow
import org.koin.compose.koinInject

internal const val TEST_TAG_THREAD_LIST = "TEST_TAG_THREAD_LIST"
internal fun testTagForAnswerPost(answerPostId: String?) = "answerPost$answerPostId"

/**
 * Displays a single post with its replies.
 */
@Composable
internal fun MetisThreadUi(
    modifier: Modifier,
    viewModel: ConversationViewModel
) {
    val postDataState: DataState<IStandalonePost> by viewModel.threadUseCase.post.collectAsState()
    val forwardMessageUseCase = viewModel.forwardMessageUseCase
    val chatListContextItem by viewModel.threadUseCase.chatListItem.collectAsState()
    val answerChatListItemState: (IAnswerPost) -> StateFlow<ChatListItem.PostItem.ThreadItem.Answer?> =
        { viewModel.threadUseCase.getAnswerChatListItem(it) }

    val clientId: Long by viewModel.clientIdOrDefault.collectAsState()

    val serverUrl by viewModel.serverUrl.collectAsState()

    val postActionFlags by viewModel.postActionFlags.collectAsState()

    postDataState.bind { it.serverPostId }.orNull()?.let { serverSidePostId ->
        ReportVisibleMetisContext(
            remember(
                viewModel.metisContext,
                serverSidePostId
            ) {
                VisibleStandalonePostDetails(viewModel.metisContext, serverSidePostId)
            }
        )
    }

    val conversationDataState by viewModel.conversation.collectAsState()

    val openedPostId by viewModel.postId.collectAsState()
    val threadReplyFocusPostId by viewModel.threadReplyFocusPostId.collectAsState()
    val shareNotice = shareNoticeOfConversation(conversationDataState.bind { it.isPrivate }.orNull())

    CompositionLocalProvider(LocalShareNotice provides shareNotice) {
        ProvideMarkwon {
            MetisThreadUi(
                modifier = modifier,
                courseId = viewModel.courseId,
                conversationId = viewModel.conversationId,
                initialReplyTextProvider = viewModel,
                conversationDataState = conversationDataState,
                postDataState = postDataState,
                chatListContextItem = chatListContextItem,
                postActionFlags = postActionFlags,
                forwardMessageUseCase = forwardMessageUseCase,
                serverUrl = serverUrl,
                emojiService = koinInject(),
                isMarkedAsDeleteList = viewModel.isMarkedAsDeleteList,
                clientId = clientId,
                answerChatListItemState = answerChatListItemState,
                actions = MetisReplyHandlerInputActions(
                    create = viewModel::createAnswerPost,
                    edit = { post, newText ->
                        val parentPost = postDataState.orNull()

                        when (post) {
                            is AnswerPostPojo -> {
                                if (parentPost == null) CompletableDeferred(
                                    MetisModificationFailure.UPDATE_POST
                                ) else viewModel.editAnswerPost(parentPost, post, newText)
                            }

                            is PostPojo -> viewModel.editPost(post, newText)
                            else -> throw NotImplementedError()
                        }
                    },
                    delete = viewModel::deletePost,
                    react = viewModel::createOrDeleteReaction,
                    save = viewModel::toggleSavePost,
                    pin =  { post ->
                        if (post is PostPojo) {
                            viewModel.togglePinPost(post)
                        } else {
                            throw NotImplementedError()
                        }
                    },
                    resolve = { post ->
                        val parentPost = postDataState.orNull()

                        if (post is AnswerPostPojo) {
                            if (parentPost == null) CompletableDeferred(
                                MetisModificationFailure.UPDATE_POST
                            ) else viewModel.toggleResolvePost(parentPost, post)
                        } else {
                            throw NotImplementedError()
                        }
                    },
                ),
                onUndoDeletePost = viewModel::undoDeletePost,
                onRequestReload = viewModel::onRequestReload,
                onRequestRetrySend = viewModel::retryCreateAnswerPost,
                generateLinkPreviews = viewModel::generateLinkPreviews,
                onRemoveLinkPreview = viewModel::removeLinkPreview,
                onFileSelect = { uri, context, onAppendMarkdown ->
                    viewModel.onFileSelected(uri, context, onAppendMarkdown)
                },
                requestReplyFocus = threadReplyFocusPostId != null && threadReplyFocusPostId == openedPostId,
                onReplyFocused = viewModel::clearThreadReplyFocus
            )
        }
    }
}

@Composable
internal fun MetisThreadUi(
    modifier: Modifier,
    courseId: Long,
    conversationId: Long,
    clientId: Long,
    postDataState: DataState<IStandalonePost>,
    conversationDataState: DataState<Conversation>,
    chatListContextItem: ChatListItem.PostItem.ThreadItem?,
    postActionFlags: PostActionFlags,
    forwardMessageUseCase: ForwardMessageUseCase,
    serverUrl: String,
    isMarkedAsDeleteList: SnapshotStateList<IBasePost>,
    emojiService: EmojiService,
    initialReplyTextProvider: InitialReplyTextProvider,
    answerChatListItemState: (IAnswerPost) -> StateFlow<ChatListItem.PostItem.ThreadItem.Answer?>,
    generateLinkPreviews: (String) -> StateFlow<List<LinkPreview>>,
    onRemoveLinkPreview: (LinkPreview, IBasePost, IStandalonePost?) -> Unit,
    actions: MetisReplyHandlerInputActions<IBasePost>,
    onUndoDeletePost: (IBasePost) -> Unit,
    onRequestReload: () -> Unit,
    onRequestRetrySend: (clientSidePostId: String, content: String) -> Unit,
    onFileSelect: (Uri, Context, (String) -> Unit) -> Unit,
    requestReplyFocus: Boolean = false,
    onReplyFocused: () -> Unit = {}
) {
    val listState = rememberLazyListState()
    val isReplyEnabled = isReplyEnabled(conversationDataState = conversationDataState)
    val context = LocalContext.current
    val conversationName by rememberDerivedConversationName(conversationDataState)
    val isConversationPrivate = conversationDataState.bind { it.isPrivate }.orNull()
    val isPostUnavailable = (postDataState as? DataState.Failure)?.throwable is PostUnavailableException

    ProvideEmojis(emojiService) {
        MetisReplyHandler(
            initialReplyTextProvider = initialReplyTextProvider,
            actions = actions,
        ) { replyMode, actionsDelegate, updateFailureStateDelegate ->
            BoxWithConstraints(modifier = modifier) {
                Column(modifier = Modifier.fillMaxSize()) {
                    BasicDataStateUi(
                        modifier = Modifier
                            .weight(1f),
                        dataState = postDataState,
                        enablePullToRefresh = false,
                        loadingText = stringResource(id = R.string.standalone_post_loading),
                        failureText = stringResource(
                            id = if (isPostUnavailable) R.string.standalone_post_unavailable else R.string.standalone_post_failure
                        ),
                        retryButtonText = stringResource(id = R.string.standalone_post_try_again),
                        failureImageVector = if (isPostUnavailable) Icons.Outlined.SpeakerNotesOff else defaultFailureImageVector(postDataState),
                        showRetryButton = !isPostUnavailable,
                        onClickRetry = onRequestReload
                    ) { post ->
                        MetisPostListHandler(
                            modifier = Modifier
                                .fillMaxSize(),
                            serverUrl = serverUrl,
                            courseId = courseId,
                            state = listState,
                            itemCount = post.orderedAnswerPostings.size,
                            order = DisplayPostOrder.REGULAR,
                            emojiService = emojiService,
                            bottomItem = post.orderedAnswerPostings.lastOrNull()
                        ) {
                            // As on iOS, tapping an image opens the image viewer in the thread only.
                            CompositionLocalProvider(LocalMarkdownImagePreviewsEnabled provides true) {
                                PostAndRepliesList(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = Spacings.ScreenHorizontalSpacing)
                                        .testTag(TEST_TAG_THREAD_LIST),
                                    post = post,
                                    chatListContextItem = chatListContextItem,
                                    postActionFlags = postActionFlags,
                                    forwardMessageUseCase = forwardMessageUseCase,
                                    clientId = clientId,
                                    serverUrl = serverUrl,
                                    courseId = courseId,
                                    conversationId = conversationId,
                                    conversationName = conversationName,
                                    isConversationPrivate = isConversationPrivate,
                                    answerChatListItemState = answerChatListItemState,
                                    isMarkedAsDeleteList = isMarkedAsDeleteList,
                                    onRequestReactWithEmoji = actionsDelegate.react,
                                    onRequestEdit = actionsDelegate.edit,
                                    onRequestDelete = actionsDelegate.delete,
                                    onRequestUndoDelete = onUndoDeletePost,
                                    onRequestResolve = actionsDelegate.resolve,
                                    onRequestPin = actionsDelegate.pin,
                                    onRequestSave = actionsDelegate.save,
                                    generateLinkPreviews = generateLinkPreviews,
                                    onRemoveLinkPreview = onRemoveLinkPreview,
                                    state = listState,
                                    onRequestRetrySend = onRequestRetrySend
                                )
                            }
                        }
                    }

                    AnimatedVisibility(visible = postDataState.isSuccess && isReplyEnabled) {
                        ReplyTextField(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = this@BoxWithConstraints.maxHeight * 0.6f),
                            replyMode = replyMode,
                            updateFailureState = updateFailureStateDelegate,
                            conversationName = conversationName,
                            placeholder = stringResource(R.string.reply_thread_placeholder),
                            onFileSelected = { uri, onAppendMarkdown ->
                                onFileSelect(uri, context, onAppendMarkdown)
                            },
                            emojiService = emojiService,
                            requestFocus = requestReplyFocus,
                            onFocusRequested = onReplyFocused
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PostAndRepliesList(
    modifier: Modifier,
    state: LazyListState,
    post: IStandalonePost,
    chatListContextItem: ChatListItem.PostItem.ThreadItem?,
    postActionFlags: PostActionFlags,
    forwardMessageUseCase: ForwardMessageUseCase,
    isMarkedAsDeleteList: SnapshotStateList<IBasePost>,
    clientId: Long,
    serverUrl: String,
    courseId: Long,
    conversationId: Long,
    conversationName: String,
    isConversationPrivate: Boolean?,
    answerChatListItemState: (IAnswerPost) -> StateFlow<ChatListItem.PostItem.ThreadItem.Answer?>,
    onRequestEdit: (IBasePost) -> Unit,
    onRequestDelete: (IBasePost) -> Unit,
    onRequestUndoDelete: (IBasePost) -> Unit,
    onRequestResolve: (IBasePost) -> Unit,
    onRequestPin: (IBasePost) -> Unit,
    onRequestSave: (IBasePost) -> Unit,
    generateLinkPreviews: (String) -> StateFlow<List<LinkPreview>>,
    onRemoveLinkPreview: (LinkPreview, IBasePost, IStandalonePost?) -> Unit,
    onRequestReactWithEmoji: (IBasePost, emojiId: String, create: Boolean) -> Unit,
    onRequestRetrySend: (clientSidePostId: String, content: String) -> Unit
) {
    val rememberPostActions: @Composable (ChatListItem.PostItem, () -> Unit) -> PostActions =
        { chatListItem: ChatListItem.PostItem, showForwardBottomSheet: () -> Unit ->
            val affectedPost = chatListItem.post
            val isMarkedForDeletion by remember(affectedPost) {
                derivedStateOf { isMarkedAsDeleteList.contains(affectedPost) }
            }
            rememberPostActions(
                chatListItem,
                postActionFlags,
                clientId,
                serverUrl = serverUrl,
                courseId = courseId,
                conversationId = conversationId,
                conversationName = conversationName,
                isMarkedForDeletion = isMarkedForDeletion,
                parentServerPostId = post.serverPostId,
                onRequestEdit = { onRequestEdit(affectedPost) },
                onRequestDelete = { onRequestDelete(affectedPost) },
                onRequestUndoDelete = { onRequestUndoDelete(affectedPost) },
                onClickReaction = { emojiId, create ->
                    onRequestReactWithEmoji(
                        affectedPost,
                        emojiId,
                        create
                    )
                },
                onReplyInThread = null,
                onResolvePost = { onRequestResolve(affectedPost) },
                onPinPost = { onRequestPin(affectedPost) },
                onForwardPost = showForwardBottomSheet,
                onSavePost = { onRequestSave(affectedPost) },
                onRequestRetrySend = {
                    onRequestRetrySend(
                        affectedPost.clientPostId ?: return@rememberPostActions,
                        affectedPost.content.orEmpty()
                    )
                }
            )
        }

    // Outside of the list, so that the dialog stays when the item of the post is disposed or replaced
    val messageShare = rememberMessageShare(
        isConversationPrivate = isConversationPrivate,
        courseId = courseId,
        conversationId = conversationId,
        threadPostId = post.clientPostId ?: post.serverPostId?.toString()
    )

    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(bottom = 4.dp),
        state = state
    ) {
        item {
            val chatListItem = chatListContextItem
                ?: ChatListItem.PostItem.ThreadItem.ContextItem.ContextPost(post)
            val linkPreviews by remember(post.content) {
                generateLinkPreviews(post.content.orEmpty())
            }.collectAsState()
            var displayForwardBottomSheet by remember(post) { mutableStateOf(false) }
            val postActions = rememberPostActions(chatListItem, { displayForwardBottomSheet = true })

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PostWithBottomSheet(
                    modifier = Modifier
                        .testTag(testTagForPost(post.standalonePostId)),
                    post = post,
                    chatListItem = chatListItem,
                    postActions = postActions,
                    displayForwardBottomSheet = displayForwardBottomSheet,
                    linkPreviews = linkPreviews,
                    forwardMessageUseCase = forwardMessageUseCase,
                    onRemoveLinkPreview = { linkPreview ->
                        onRemoveLinkPreview(linkPreview, post, null)
                    },
                    isMarkedAsDeleteList = isMarkedAsDeleteList,
                    displayHeader = true,
                    joinedItemType = PostItemViewJoinedType.PARENT,
                    clientId = clientId,
                    onClick = {},
                    dismissForwardBottomSheet = { displayForwardBottomSheet = false },
                    messageShare = messageShare
                )

                PostActionBar(
                    modifier = Modifier.fillMaxWidth(),
                    post = post,
                    postActions = postActions,
                    repliesCount = post.orderedAnswerPostings.size
                )

                Box {}
            }
        }

        itemsIndexed(
            post.orderedAnswerPostings,
            key = { index, post -> post.clientPostId ?: index }
        ) { index, answerPost ->
            val answerChatListItem = answerChatListItemState(answerPost).collectAsState()
            val chatListAnswerItem =
                answerChatListItem.value ?: ChatListItem.PostItem.ThreadItem.Answer.AnswerPost(
                    answerPost
                )
            val answerPostLinkPreviews by remember(answerPost.content) {
                generateLinkPreviews(answerPost.content.orEmpty())
            }.collectAsState()
            var displayForwardBottomSheet by remember(answerPost) { mutableStateOf(false) }
            val postActions = rememberPostActions(
                chatListAnswerItem, { displayForwardBottomSheet = true }
            )

            PostWithBottomSheet(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTagForAnswerPost(answerPost.clientPostId)),
                post = answerPost,
                postActions = postActions,
                linkPreviews = answerPostLinkPreviews,
                forwardMessageUseCase = forwardMessageUseCase,
                onRemoveLinkPreview = { linkPreview ->
                    onRemoveLinkPreview(linkPreview, answerPost, post as? IStandalonePost)
                },
                isMarkedAsDeleteList = isMarkedAsDeleteList,
                chatListItem = chatListAnswerItem,
                displayForwardBottomSheet = displayForwardBottomSheet,
                clientId = clientId,
                displayHeader = shouldDisplayHeader(
                    index = index,
                    post = answerPost,
                    postCount = post.orderedAnswerPostings.size,
                    order = DisplayPostOrder.REGULAR,
                    getPost = post.orderedAnswerPostings::get
                ),
                joinedItemType = determinePostItemViewJoinedType(
                    index = index,
                    post = answerPost,
                    postCount = post.orderedAnswerPostings.size,
                    order = DisplayPostOrder.REGULAR,
                    getPost = post.orderedAnswerPostings::get
                ),
                onClick = {},
                dismissForwardBottomSheet = { displayForwardBottomSheet = false },
                messageShare = messageShare
            )
        }
    }
}
