package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.input.TextFieldValue
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import androidx.compose.ui.unit.LayoutDirection
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.ProvideMarkwon
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.core.ui.test.BottomSheetClickWorkaroundTheme
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.service.impl.EmojiServiceStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.MetisModificationFailure
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.model.LinkPreview
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.ChatListItem
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.MetisChatList
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.PostsDataState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.ForwardMessageUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActionFlags
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.InitialReplyTextProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.MetisReplyHandlerInputActions
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.ReplyMode
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.ReplyTextField
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.AutoCompleteHint
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.AutoCompleteHintCollection
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.AutoCompleteType
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.LocalReplyAutoCompleteHintProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.ReplyAutoCompleteHintProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.thread.ConversationThreadUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.thread.MetisThreadUi
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.AnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.DisplayPriority
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IBasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IStandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.UserRole
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.AnswerPostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.ReactionPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.LocalVisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisiblePostList
import de.tum.informatics.www1.artemis.native_app.feature.metistest.VisibleMetisContextManagerMock
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Clock


private fun User.asConversationUser(isRequestingUser: Boolean = false): ConversationUser {
    return ConversationUser(
        id = id,
        name = name,
        imageUrl = null,
        isRequestingUser = isRequestingUser
    )
}

abstract class BaseChatUITest : BaseComposeTest() {

    val clientId = 20L
    val simplePostId = 1L
    val simpleAnswerPostId = 2L

    private val course: Course = Course(id = 1)

    val currentUser = User(
        id = clientId,
        name = "Current user"
    )
    val otherUser = User(
        id = 1234,
        name = "Other user"
    )

    val conversation = OneToOneChat(
        id = 2,
        members = listOf(
            currentUser.asConversationUser(isRequestingUser = true),
            otherUser.asConversationUser()
        )
    )

    val reactions = listOf(
        ReactionPojo(
            emojiId = "rocket",
            authorId = currentUser.id,
            username = currentUser.username ?: "author name",
            id = 1,
            creationDate = Clock.System.now()
        ),
        ReactionPojo(
            emojiId = "tada",
            authorId = otherUser.id,
            username = otherUser.username ?: "other author name",
            id = 2,
            creationDate = Clock.System.now()
        )
    )

    val simplePostContent = "Simple post content"
    val simpleAnswerContent = "Simple answer content"

    fun simplePost(
        postAuthor: User,
        isSaved: Boolean = false
    ): StandalonePost = StandalonePost(
        id = simplePostId,
        author = postAuthor,
        content = simplePostContent,
        isSaved = isSaved
    )

    fun simpleThreadPostWithAnswer(
        postAuthor: User,
        answerAuthor: User,
    ): StandalonePost {
        val basePost = simplePost(postAuthor)
        val answerPost = AnswerPost(
            id = simpleAnswerPostId,
            author = answerAuthor,
            content = simpleAnswerContent,
            post = basePost
        )
        return basePost.copy(answers = listOf(answerPost))
    }

    val answers = (0..2).map { index ->
        AnswerPostPojo(
            parentPostId = "client-id",
            parentAuthorIdCache = AnswerPostPojo.ParentAuthorIdCache(clientId),
            postId = "answer-client-id-$index",
            resolvesPost = false,
            basePostingCache = AnswerPostPojo.BasePostingCache(
                serverPostId = index.toLong(),
                authorId = clientId,
                creationDate = Clock.System.now(),
                updatedDate = null,
                content = "Answer Post content $index",
                authorRole = UserRole.USER,
                authorName = "author name",
                authorImageUrl = null,
                isSaved = false,
                hasForwardedMessages = false
            ),
            reactions = emptyList(),
            serverPostIdCache = AnswerPostPojo.ServerPostIdCache(
                serverPostId = index.toLong()
            )
        )
    }

    val posts = (0..2).map { index ->
        PostPojo(
            clientPostId = "client-id-$index",
            serverPostId = index.toLong(),
            content = "Post content $index",
            resolved = false,
            updatedDate = null,
            creationDate = Clock.System.now(),
            authorId = clientId,
            title = null,
            authorName = "author name",
            authorRole = UserRole.USER,
            authorImageUrl = null,
            courseWideContext = null,
            tags = emptyList(),
            answers = if (index == 0) answers else emptyList(),
            reactions = if (index == 0) reactions else emptyList(),
            displayPriority = DisplayPriority.NONE,
            isSaved = false,
            hasForwardedMessages = index == 1
        )
    }

    val forwardedPosts = listOf(
        posts[2].copy(
            clientPostId = "client-id-forwarded",
            serverPostId = 10101.toLong(),
            content = "Post content forwarded",
            authorName = "author name forwarded"
        )
    )

    private val linkPreviewStateFlow = MutableStateFlow(
        listOf(
            LinkPreview(
                title = "Test URL Title",
                description = "This is a test url description.",
                image = "https://example.com",
                url = "https://example.com",
                shouldPreviewBeShown = false
            )
        )
    )

    @SuppressLint("UnrememberedMutableState")
    fun setupThreadUi(
        post: IStandalonePost,
        onResolvePost: ((IBasePost) -> Deferred<MetisModificationFailure>)? = { CompletableDeferred() },
        onPinPost: ((IBasePost) -> Deferred<MetisModificationFailure>)? = { CompletableDeferred() },
        isAbleToPin: Boolean = false,
        isAtLeastTutorInCourse: Boolean = false,
        hasModerationRights: Boolean = false,
        conversation: Conversation = this.conversation,
        serverUrl: String = "",
        conversationDataState: DataState<Conversation> = DataState.Success(conversation),
        imageProvider: ArtemisImageProvider? = null,
        postDataState: () -> DataState<IStandalonePost> = { DataState.Success(post) },
        requestReplyFocus: () -> Boolean = { false },
        onReplyFocused: () -> Unit = {},
    ) {
        val threadUseCase = mockk<ConversationThreadUseCase>()
        val forwardMessageUseCaseMock = mockk<ForwardMessageUseCase>()
        val testFlow = MutableStateFlow<ChatListItem.PostItem.ThreadItem.Answer?>(null)
        every { threadUseCase.getAnswerChatListItem(any()) } returns testFlow

        val chatListItem = if (post.hasForwardedMessages == true) {
            ChatListItem.PostItem.ThreadItem.ContextItem.ContextPostWithForwardedMessage(post, forwardedPosts, course.id!!)
        } else {
            ChatListItem.PostItem.ThreadItem.ContextItem.ContextPost(post)
        }

        composeTestRule.setContent {
            BottomSheetClickWorkaroundTheme {
                ProvideImagesIfGiven(imageProvider) {
                    MetisThreadUi(
                        modifier = Modifier.fillMaxSize(),
                        courseId = course.id!!,
                        conversationId = conversation.id,
                        clientId = clientId,
                        postDataState = postDataState(),
                        conversationDataState = conversationDataState,
                        postActionFlags = PostActionFlags(
                            isAbleToPin = isAbleToPin,
                            isAtLeastTutorInCourse = isAtLeastTutorInCourse,
                            hasModerationRights = hasModerationRights,
                        ),
                        generateLinkPreviews = { _ -> linkPreviewStateFlow },
                        onRemoveLinkPreview = { _, _, _ -> CompletableDeferred<MetisModificationFailure>() },
                        serverUrl = serverUrl,
                        forwardMessageUseCase = forwardMessageUseCaseMock,
                        isMarkedAsDeleteList = mutableStateListOf(),
                        emojiService = EmojiServiceStub,
                        chatListContextItem = chatListItem,
                        answerChatListItemState = { answer -> threadUseCase.getAnswerChatListItem(answer) },
                        initialReplyTextProvider = remember { TestInitialReplyTextProvider() },
                        actions = MetisReplyHandlerInputActions.empty<IBasePost>().copy(
                            pin = onPinPost,
                            resolve = onResolvePost,
                        ),
                        onUndoDeletePost = {},
                        onRequestReload = {},
                        onRequestRetrySend = { _, _ -> },
                        onFileSelect = { _, _, _ -> },
                        requestReplyFocus = requestReplyFocus(),
                        onReplyFocused = onReplyFocused,
                    )
                }
            }
        }
    }

    // In the app, the screen around the thread provides Markwon with the image loader.
    @Composable
    private fun ProvideImagesIfGiven(imageProvider: ArtemisImageProvider?, content: @Composable () -> Unit) {
        if (imageProvider == null) {
            content()
            return
        }
        CompositionLocalProvider(LocalArtemisImageProvider provides imageProvider) {
            ProvideMarkwon(content = content)
        }
    }

    @SuppressLint("UnrememberedMutableState")
    fun setupChatUi(
        posts: List<IStandalonePost>,
        postsState: State<List<IStandalonePost>>? = null,
        currentUser: User = User(id = clientId),
        isAbleToPin: Boolean = false,
        isAtLeastTutorInCourse: Boolean = false,
        hasModerationRights: Boolean = false,
        forwardedPosts: List<IStandalonePost?> = this.forwardedPosts,
        isReplyEnabled: Boolean = true,
        postsDataState: PostsDataState? = null,
        initialReplyTextProvider: InitialReplyTextProvider = TestInitialReplyTextProvider(),
        serverUrl: String = "",
        isConversationPrivate: Boolean? = true,
        isMarkedAsDeleteList: SnapshotStateList<IBasePost> = mutableStateListOf(),
        artemisContextProvider: ArtemisContextProvider? = null,
        imageProvider: ArtemisImageProvider? = null,
        onPinPost: (IStandalonePost) -> Deferred<MetisModificationFailure> = { CompletableDeferred() },
        onClickViewPost: (StandalonePostId) -> Unit = {},
        onSwipeToReply: ((StandalonePostId) -> Unit)? = null,
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        listState: LazyListState? = null,
    ) {
        composeTestRule.setContent {
            BottomSheetClickWorkaroundTheme {
                CompositionLocalProvider(
                    LocalLayoutDirection provides layoutDirection,
                    LocalArtemisImageProvider provides ArtemisImageProviderStub(),
                    LocalArtemisContextProvider provides (artemisContextProvider ?: LocalArtemisContextProvider.current),
                    LocalVisibleMetisContextManager provides VisibleMetisContextManagerMock.also {
                        it.registerMetisContext(
                            VisiblePostList(
                                MetisContext.Conversation(
                                    courseId = course.id!!,
                                    conversationId = conversation.id
                                )
                            )
                        )
                    }
                ) {
                    val list = (postsState?.value ?: posts).map { post ->
                        if (post.hasForwardedMessages == true) {
                            ChatListItem.PostItem.IndexedItem.PostWithForwardedMessage(
                                post = post,
                                answers = post.answers.orEmpty(),
                                forwardedPosts = forwardedPosts,
                                courseId = course.id!!
                            )
                        } else {
                            ChatListItem.PostItem.IndexedItem.Post(post, post.answers.orEmpty())
                        }
                    }.toMutableList()
                    val forwardMessageUseCaseMock = mockk<ForwardMessageUseCase>()
                    ProvideImagesIfGiven(imageProvider) {
                        MetisChatList(
                            modifier = Modifier.fillMaxSize(),
                            initialReplyTextProvider = initialReplyTextProvider,
                            posts = postsDataState ?: PostsDataState.Loaded.WithList(list, PostsDataState.NotLoading),
                            clientId = currentUser.id,
                            postActionFlags = PostActionFlags(
                                isAbleToPin = isAbleToPin,
                                isAtLeastTutorInCourse = isAtLeastTutorInCourse,
                                hasModerationRights = hasModerationRights,
                            ),
                            serverUrl = serverUrl,
                            forwardMessageUseCase = forwardMessageUseCaseMock,
                            courseId = course.id!!,
                            conversationId = conversation.id,
                            isConversationPrivate = isConversationPrivate,
                            state = listState ?: rememberLazyListState(),
                            emojiService = EmojiServiceStub,
                            isMarkedAsDeleteList = isMarkedAsDeleteList,
                            bottomItem = null,
                            isReplyEnabled = isReplyEnabled,
                            generateLinkPreviews = { _ -> linkPreviewStateFlow },
                            onRemoveLinkPreview = { _, _, _ -> CompletableDeferred<MetisModificationFailure>() },
                            actions = MetisReplyHandlerInputActions.empty<IStandalonePost>().copy(
                                pin = onPinPost,
                            ),
                            onUndoDeletePost = {},
                            onClickViewPost = onClickViewPost,
                            onSwipeToReply = onSwipeToReply,
                            onRequestRetrySend = { _ -> },
                            conversationName = "Title",
                            onFileSelected = { _, _ -> }
                        )
                    }
                }
            }
        }
    }

    // ############################## REPLY TEXT FIELD SETUP ########################################

    private val autoCompleteHints = listOf(
        AutoCompleteHintCollection(
            type = AutoCompleteType.USERS,
            items = listOf(
                AutoCompleteHint.Data("User1", "<User1>", "1"),
                AutoCompleteHint.Data("User2", "<User2>", "2"),
                AutoCompleteHint.Data("User3", "<User3>", "3"),
            )
        )
    )

    private val hintProviderStub = object : ReplyAutoCompleteHintProvider {
        override val isFaqEnabled: Boolean = false
        override val legalTagChars: List<Char> = listOf('@')
        override fun produceAutoCompleteHints(tagChar: Char, query: String): Flow<DataState<List<AutoCompleteHintCollection>>> {
            return flowOf(DataState.Success(autoCompleteHints))
        }
    }

    fun setupReplyTextField(composerModifier: Modifier = Modifier.fillMaxWidth(), initialText: String = "", onSourceChanged: (TextFieldValue) -> Unit = {}) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalReplyAutoCompleteHintProvider provides hintProviderStub) {
                val text = remember { mutableStateOf(TextFieldValue(initialText)) }

                Column {
                    // This Spacer is required to allocate some space where the autocompletion dialog can be
                    // displayed above the TextField.
                    Spacer(modifier = Modifier.weight(1f))

                    ReplyTextField(
                        modifier = composerModifier,
                        replyMode = ReplyMode.NewMessage(
                            text,
                            onUpdateTextUpstream = { text.value = it; onSourceChanged(it) }
                        ) {
                            CompletableDeferred()
                        },
                        updateFailureState = {},
                        conversationName = "TestChat",
                        onFileSelected = { _, _ -> },
                        surfaceShape = MaterialTheme.shapes.large,
                        emojiService = EmojiServiceStub
                    )
                }
            }
        }
    }
}
