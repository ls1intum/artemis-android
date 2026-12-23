package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload.UploadContentReader
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload.UploadContentTooLargeException
import android.widget.Toast
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.content.ContextCompat.getString
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.flatMapLatest
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.holdLatestLoaded
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.onSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.PostArtemisMarkdownTransformer
import de.tum.informatics.www1.artemis.native_app.core.ui.serverUrlStateFlow
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.FaqRepository
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.saved_posts.service.SavedPostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.model.FileValidationConstants.isImage
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.network.MetisModificationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.ReplyTextStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.StoredReplyDraft
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.MetisModificationFailure
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.asMetisModificationFailure
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.model.Link
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.model.LinkPreview
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.MetisModificationTask
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.post.util.LinkPreviewUtil
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.ConversationChatListUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.ForwardMessageUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActionFlags
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.canDeleteOtherUsersPosts
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.InitialReplyTextProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.AutoCompletionUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.util.MarkdownEditEngine
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.thread.ConversationThreadUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.AnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.DisplayPriority
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IAnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IBasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ISavedPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IStandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.Reaction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.SavedPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.hasModerationRights
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.BasePostingEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.AnswerPostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.getConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.subscribeToConversationUpdates
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.MetisViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.connection.notConnectedBannerVisible
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

// A buffer is added to the delay to account for additional delays
// NOTE: This is only for the viewModel. Check PostItem.kt for the visible delay in the UI.
private const val undoDeleteDelayFromUi = 6000L
private const val bufferDelay = 1000L
private const val undoDeleteDelay = undoDeleteDelayFromUi + bufferDelay

internal open class ConversationViewModel(
    val courseId: Long,
    val conversationId: Long,
    initialPostId: StandalonePostId?,
    private val websocketProvider: WebsocketProvider,
    private val metisModificationService: MetisModificationService,
    private val metisStorageService: MetisStorageService,
    private val savedPostService: SavedPostService,
    protected val serverConfigurationService: ServerConfigurationService,
    private val accountService: AccountService,
    private val networkStatusProvider: NetworkStatusProvider,
    private val conversationService: ConversationService,
    private val replyTextStorageService: ReplyTextStorageService,
    courseService: CourseService,
    private val createPostService: CreatePostService,
    faqRepository: FaqRepository,
    accountDataService: AccountDataService,
    private val metisService: MetisService,
    sessionGate: SessionGate,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : MetisViewModel(
    courseService,
    accountDataService,
    networkStatusProvider,
    websocketProvider,
    coroutineContext,
    courseId
), InitialReplyTextProvider {

    private var currentlySavingPost = false

    private val onRequestSoftReload = onReloadRequestAndWebsocketReconnect

    val metisContext = MetisContext.Conversation(courseId, conversationId)

    /**
     * The session this conversation was opened in. All local writes of this ViewModel belong to it and are discarded
     * once it ended, also when they were started before.
     */
    private val session: Deferred<SessionSnapshot?> = viewModelScope.async(coroutineContext) {
        sessionGate.awaitSnapshot()
    }

    private suspend fun sessionToken(): SessionToken? = session.await()?.token

    private val _postId: MutableStateFlow<StandalonePostId?> = MutableStateFlow(initialPostId)
    val postId: StateFlow<StandalonePostId?> = _postId

    // Set by swipe to reply; the thread focuses its reply field once and then clears it.
    private val _threadReplyFocusPostId: MutableStateFlow<StandalonePostId?> = MutableStateFlow(null)
    val threadReplyFocusPostId: StateFlow<StandalonePostId?> = _threadReplyFocusPostId

    private val deleteJobs = mutableMapOf<IBasePost, Job>()
    val isMarkedAsDeleteList = mutableStateListOf<IBasePost>()

    val conversation: StateFlow<DataState<Conversation>> = flatMapLatest(
        serverConfigurationService.serverUrl,
        accountService.authToken,
        onReloadRequestAndWebsocketReconnect.onStart { emit(Unit) }
    ) { serverUrl, authToken, _ ->
        retryOnInternet(networkStatusProvider.currentNetworkStatus) {
            conversationService.getConversation(
                courseId = metisContext.courseId,
                conversationId = metisContext.conversationId,
                authToken = authToken,
                serverUrl = serverUrl
            )
        }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    val chatListUseCase = ConversationChatListUseCase(
        viewModelScope = viewModelScope,
        metisService = metisService,
        metisStorageService = metisStorageService,
        metisContext = metisContext,
        onRequestSoftReload = onRequestSoftReload,
        serverConfigurationService = serverConfigurationService,
        sessionGate = sessionGate,
        conversation = conversation,
        coroutineContext = coroutineContext,
        courseId = courseId,
    )

    val threadUseCase = ConversationThreadUseCase(
        metisContext = metisContext,
        postId = postId.filterNotNull(),
        onRequestSoftReload = onRequestSoftReload,
        viewModelScope = viewModelScope,
        metisStorageService = metisStorageService,
        metisService = metisService,
        networkStatusProvider = networkStatusProvider,
        serverConfigurationService = serverConfigurationService,
        accountService = accountService,
        sessionGate = sessionGate,
        coroutineContext = coroutineContext,
        courseId = courseId
    )

    val autoCompletionUseCase = AutoCompletionUseCase(
        courseId = courseId,
        metisContext = metisContext,
        viewModelScope = viewModelScope,
        conversationService = conversationService,
        faqRepository = faqRepository,
        accountService = accountService,
        serverConfigurationService = serverConfigurationService,
        networkStatusProvider = networkStatusProvider,
        course = course,
        coroutineContext = coroutineContext
    )

    val forwardMessageUseCase = ForwardMessageUseCase(
        courseId = courseId,
        conversationService = conversationService,
        accountService = accountService,
        createPostService = createPostService,
        sessionToken = ::sessionToken,
        serverConfigurationService = serverConfigurationService,
        networkStatusProvider = networkStatusProvider,
        savedStateHandle = SavedStateHandle(),
        coroutineContext = coroutineContext,
        onUploadFile = ::onFileSelected
    )

    /**
     * Manages updating from the websocket.
     */
    private val webSocketUpdateUseCase = ConversationWebSocketUpdateUseCase(
        websocketProvider = websocketProvider,
        metisStorageService = metisStorageService
    )

    // The permissions below keep their last known value while a reload is loading, so the post actions do not flicker.
    private val hasModerationRights: StateFlow<Boolean> = conversation
        .filterNot { it is DataState.Loading }
        .map {
            it.bind { conversation -> canDeleteOtherUsersPosts(conversation) }
                .orElse(false)
        }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    val conversationDataStatus: StateFlow<DataStatus> = combine(
        websocketProvider.isConnected,
        chatListUseCase.dataStatus,
        postId.flatMapLatest { postId ->
            if (postId != null) threadUseCase.dataStatus else flowOf(DataStatus.UpToDate)
        }
    ) { websocketConnected, chatListStatus, threadStatus ->
        when {
            !websocketConnected -> DataStatus.Outdated
            else -> minOf(chatListStatus, threadStatus)
        }
    }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DataStatus.Outdated)

    val isNotConnectedBannerVisible: StateFlow<Boolean> = websocketProvider
        .isConnected
        .notConnectedBannerVisible()
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)


    val latestUpdatedConversation: StateFlow<DataState<Conversation>> = flatMapLatest(
        conversation.holdLatestLoaded(),
        clientId.filterSuccess()
    ) { conversationDataState, clientId ->
        websocketProvider.subscribeToConversationUpdates(clientId, metisContext.courseId)
            .filter { it.conversation.id == metisContext.conversationId }
            .filter { it.action == MetisCrudAction.UPDATE }
            .map<ConversationWebsocketDto, DataState<Conversation>> { DataState.Success(it.conversation) }
            .onStart { emit(conversationDataState) }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    /**
     * Emits when the server removes the user from this conversation (it sends DELETE on the membership topic).
     * Deliberately cold and without replay: this view model outlives the screen, so a stored removal would close
     * the conversation again after the user has been added back.
     */
    val conversationRemoved: Flow<Unit> = clientId.filterSuccess()
        .flatMapLatest { clientId ->
            websocketProvider.subscribeToConversationUpdates(clientId, metisContext.courseId)
        }
        .filter { it.conversation.id == metisContext.conversationId }
        .filter { it.action == MetisCrudAction.DELETE }
        .map { }

    private val isAbleToPin: StateFlow<Boolean> = conversation
        .filterNot { it is DataState.Loading }
        .map { conversation ->
            conversation.bind {
                when (it) {
                    // Group Chat: Only Creator can pin
                    is GroupChat -> it.isCreator
                    // Channel: Only Moderators can pin
                    is ChannelChat -> it.hasModerationRights
                    else -> true
                }
            }.orElse(false)
        }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    val postActionFlags: StateFlow<PostActionFlags> = combine(
        isAbleToPin,
        hasModerationRights,
        isAtLeastTutorInCourse
    ) { isAbleToPin, hasModerationRights, isAtLeastTutorInCourse ->
        PostActionFlags(
            isAbleToPin = isAbleToPin,
            hasModerationRights = hasModerationRights,
            isAtLeastTutorInCourse = isAtLeastTutorInCourse
        )
    }.stateIn(
        scope = viewModelScope + coroutineContext,
        started = SharingStarted.Eagerly,
        initialValue = PostActionFlags(
            isAbleToPin = false,
            hasModerationRights = false,
            isAtLeastTutorInCourse = false
        )
    )

    override val newMessageText: MutableStateFlow<TextFieldValue> =
        MutableStateFlow(TextFieldValue(""))

    private data class ReplyDraftKey(val serverHost: String, val postId: StandalonePostId?)
    private data class SentReplyDraft(
        val key: ReplyDraftKey?,
        val postId: StandalonePostId?,
        val draft: StoredReplyDraft,
        val pendingWrite: Job?
    )

    override val handlesAcceptedSend: Boolean = true

    private val replyDraftKeys = combine(serverConfigurationService.host, postId) { host, post ->
        ReplyDraftKey(host, post)
    }.distinctUntilChanged()
    override val editorSessionKey: Flow<Any?> = replyDraftKeys

    private var activeDraftKey: ReplyDraftKey? = null
    private val draftTextByKey = mutableMapOf<ReplyDraftKey, TextFieldValue>()
    private val draftRevisionByKey = mutableMapOf<ReplyDraftKey, String?>()
    private val dirtyDraftRevisions = mutableMapOf<ReplyDraftKey, String>()
    private val pendingDraftWrites = mutableMapOf<ReplyDraftKey, Job>()
    private val replyDraftStorageMutex = Mutex()

    val serverUrl = serverUrlStateFlow(serverConfigurationService)

    init {
        // Receive websocket updates and store them in the db.
        viewModelScope.launch(coroutineContext) {
            val token = sessionToken() ?: return@launch
            combine(
                serverConfigurationService.host,
                clientId.filterSuccess()
            ) { host, clientId -> host to clientId }
                .collect { (host, clientId) ->
                    webSocketUpdateUseCase.updatePosts(
                        token = token,
                        host = host,
                        context = metisContext,
                        clientId = clientId
                    )
                }
        }
    }

    var onCloseThread: (() -> Unit)? = null

    /**
     * Handles a reaction click. If the client has already reacted, it deletes the reaction.
     * Otherwise it creates a reaction with the same emoji id.
     */
    fun createOrDeleteReaction(
        post: IBasePost,
        emojiId: String,
        create: Boolean
    ): MetisModificationTask {
        return viewModelScope.async(coroutineContext) {
            if (create) {
                createReactionImpl(
                    emojiId,
                    post.getAsAffectedPost()
                        ?: return@async MetisModificationFailure.DELETE_REACTION
                )
            } else {
                val clientId = clientId.value.orNull()
                    ?: return@async MetisModificationFailure.DELETE_REACTION

                val exitingReactionId = post
                    .reactions
                    .orEmpty()
                    .filter { it.emojiId == emojiId }
                    .firstOrNull { it.creatorId == clientId }
                    ?.id
                    ?: return@async MetisModificationFailure.DELETE_REACTION

                deleteReactionImpl(exitingReactionId)
            }
        }
    }

    private suspend fun createReactionImpl(
        emojiId: String,
        post: MetisModificationService.AffectedPost
    ): MetisModificationFailure? {
        val networkResponse: NetworkResponse<Reaction> = metisModificationService.createReaction(
            context = metisContext,
            post = post,
            emojiId = emojiId,
            serverUrl = serverConfigurationService.serverUrl.first(),
            authToken = accountService.authToken.first()
        )

        return networkResponse.bind<MetisModificationFailure?> { null }
            .or(MetisModificationFailure.CREATE_REACTION)
    }

    private suspend fun deleteReactionImpl(reactionId: Long): MetisModificationFailure? {
        val success = metisModificationService.deleteReaction(
            context = metisContext,
            reactionId = reactionId,
            serverUrl = serverConfigurationService.serverUrl.first(),
            authToken = accountService.authToken.first()
        ).or(false)

        return if (success) null else MetisModificationFailure.DELETE_REACTION
    }

    /**
     * Handles a click on resolve or does not resolve post.
     * It updates the post accordingly.
     */
    fun toggleResolvePost(
        parentPost: IStandalonePost,
        post: AnswerPostPojo
    ): MetisModificationTask {
        return viewModelScope.async(coroutineContext) {
            val conversation =
                loadConversation() ?: return@async MetisModificationFailure.UPDATE_POST

            val resolved = !post.resolvesPost
            val serializedParentPost = StandalonePost(parentPost, conversation)
            val newPost = AnswerPost(post, serializedParentPost).copy(resolvesPost = resolved)

            metisModificationService.updateAnswerPost(
                context = metisContext,
                post = newPost,
                serverUrl = serverConfigurationService.serverUrl.first(),
                authToken = accountService.authToken.first()
            )
                .asMetisModificationFailure(MetisModificationFailure.UPDATE_POST)
        }
    }

    fun togglePinPost(post: IStandalonePost): MetisModificationTask {
        return viewModelScope.async(coroutineContext) {
            val conversation =
                loadConversation() ?: return@async MetisModificationFailure.UPDATE_POST

            val newDisplayPriority = if (post.displayPriority == DisplayPriority.PINNED) {
                DisplayPriority.NONE
            } else {
                DisplayPriority.PINNED
            }

            val newPost = when (post) {
                is StandalonePost -> post.copy(displayPriority = newDisplayPriority)
                is PostPojo -> StandalonePost(
                    post = post.copy(displayPriority = newDisplayPriority),
                    conversation = conversation
                )

                else -> throw IllegalArgumentException()
            }

            metisModificationService.updatePostDisplayPriority(
                context = metisContext,
                post = newPost,
                serverUrl = serverConfigurationService.serverUrl.first(),
                authToken = accountService.authToken.first(),
            )
                .asMetisModificationFailure(MetisModificationFailure.UPDATE_POST)
        }
    }

    fun toggleSavePost(post: IBasePost): MetisModificationTask {
        // To prevent multiple unnecessary calls to the server.
        if (currentlySavingPost) return CompletableDeferred(null)
        currentlySavingPost = true

        return viewModelScope.async(coroutineContext) {
            val response = if (post.isSaved == true) {
                savedPostService.deleteSavedPost(
                    post = post,
                    authToken = accountService.authToken.first(),
                    serverUrl = serverConfigurationService.serverUrl.first()
                )
            } else {
                savedPostService.savePost(
                    post = post,
                    authToken = accountService.authToken.first(),
                    serverUrl = serverConfigurationService.serverUrl.first()
                )
            }

            currentlySavingPost = false
            response.bind { onRequestReload() }   // Currently changing save status does not trigger a websocket update
                .asMetisModificationFailure(MetisModificationFailure.UPDATE_POST)

        }
    }

    fun deletePost(post: IBasePost): MetisModificationTask {
        isMarkedAsDeleteList.add(post)
        deleteJobs[post]?.cancel()

        val deleteJob = viewModelScope.async(coroutineContext) {
            try {
                delay(undoDeleteDelay)

                if (isMarkedAsDeleteList.contains(post)) {
                    metisModificationService.deletePost(
                        metisContext,
                        post.getAsAffectedPost() ?: return@async MetisModificationFailure.DELETE_POST,
                        serverConfigurationService.serverUrl.first(),
                        accountService.authToken.first()
                    )
                        .bind { if (it) null else MetisModificationFailure.DELETE_POST }
                        .or(MetisModificationFailure.DELETE_POST)
                        .also { if (it != MetisModificationFailure.DELETE_POST && post is IStandalonePost) onCloseThread?.invoke() }
                } else {
                    null
                }
            } finally {
                deleteJobs.remove(post)
                isMarkedAsDeleteList.remove(post)
            }
        }
        deleteJobs[post] = deleteJob

        return deleteJob
    }

    fun undoDeletePost(post: IBasePost) {
        deleteJobs[post]?.cancel()
        deleteJobs.remove(post)
        isMarkedAsDeleteList.remove(post)
    }

    fun editPost(post: IStandalonePost, newText: String): MetisModificationTask {
        return viewModelScope.async(coroutineContext) {
            val serverHost = serverConfigurationService.host.first()
            val conversation =
                loadConversation() ?: return@async MetisModificationFailure.UPDATE_POST

            val newPost = when (post) {
                is StandalonePost -> post.copy(content = newText)
                is PostPojo -> StandalonePost(
                    post = post.copy(content = newText),
                    conversation = conversation
                )

                else -> throw IllegalArgumentException()
            }

            metisModificationService.updateStandalonePost(
                context = metisContext,
                post = newPost,
                serverUrl = serverConfigurationService.serverUrl.first(),
                authToken = accountService.authToken.first()
            )
                .onSuccess { updatedPost ->
                    sessionToken()?.let { token ->
                        metisStorageService.updatePost(token, serverHost, metisContext, updatedPost)
                    }
                }
                .asMetisModificationFailure(MetisModificationFailure.UPDATE_POST)
        }
    }

    fun editAnswerPost(
        parentPost: IStandalonePost,
        post: AnswerPostPojo,
        newText: String
    ): MetisModificationTask {
        return viewModelScope.async(coroutineContext) {
            val conversation =
                loadConversation() ?: return@async MetisModificationFailure.UPDATE_POST

            val serializedParentPost = StandalonePost(parentPost, conversation)
            val newPost = AnswerPost(post, serializedParentPost).copy(content = newText)

            metisModificationService.updateAnswerPost(
                context = metisContext,
                post = newPost,
                serverUrl = serverConfigurationService.serverUrl.first(),
                authToken = accountService.authToken.first()
            )
                .onSuccess { onRequestReload() }
                .asMetisModificationFailure(MetisModificationFailure.UPDATE_POST)
        }
    }

    fun removeLinkPreview(
        linkPreview: LinkPreview,
        post: IBasePost,
        parentPost: IStandalonePost?
    ): MetisModificationTask {
        val newContent = LinkPreviewUtil.removeLinkPreview(post.content.orEmpty(), linkPreview.url)
        return when (post) {
            is IStandalonePost -> editPost(post, newContent)
            is AnswerPostPojo -> {
                parentPost?.let { editAnswerPost(it, post, newContent) } ?: throw IllegalArgumentException()
            }
            else -> throw IllegalArgumentException()
        }
    }

    fun generateLinkPreviews(postContent: String): StateFlow<List<LinkPreview>> =
        combine(
            accountService.authToken,
            serverConfigurationService.serverUrl
        ) { authToken, serverUrl ->
            val links = LinkPreviewUtil.generatePreviewableLinks(postContent)
                .filter { it.isLinkPreviewRemoved != true }
                .take(LinkPreviewUtil.MAX_LINK_PREVIEWS_PER_MESSAGE)

            val previews = links.map { link ->
                viewModelScope.async {
                    fetchPreview(link, authToken, serverUrl)
                }
            }.awaitAll().filterNotNull()
            previews
        }.stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, emptyList())

    private suspend fun fetchPreview(
        link: Link,
        authToken: String,
        serverUrl: String
    ): LinkPreview? {
        return retryOnInternet(networkStatusProvider.currentNetworkStatus) {
            metisService.fetchLinkPreview(
                url = link.value,
                authToken = authToken,
                serverUrl = serverUrl
            ).bind { preview ->
                preview?.takeIf { it.isValid() }?.apply {
                    shouldPreviewBeShown = true
                }
            }
        }.filterSuccess().firstOrNull()
    }

    init {
        // A server switch and a thread switch both select a different draft.
        viewModelScope.launch(coroutineContext) {
            replyDraftKeys.collectLatest { key ->
                activeDraftKey = key
                newMessageText.value = draftTextByKey[key] ?: TextFieldValue()
                replyTextStorageService.observeStoredReplyDraft(
                    key.serverHost, courseId, conversationId, getPostId(key.postId)
                ).collect { stored ->
                    // A delayed hydration event must not replace newer local input.
                    if (!dirtyDraftRevisions.containsKey(key)) reconcileDraft(key, stored)
                }
            }
        }
    }

    /**
     * Emits to onRequestReload. If the websocket is currently not connected, requests a reconnect to the websocket
     */
    override fun onRequestReload() {
        super.onRequestReload()

        viewModelScope.launch(coroutineContext) {
            if (!websocketProvider.isConnected.first()) {
                websocketProvider.requestTryReconnect()
            }
        }
    }

    override fun updateInitialReplyText(text: TextFieldValue) {
        val targetPostId = _postId.value
        viewModelScope.launch(coroutineContext + NonCancellable, start = CoroutineStart.UNDISPATCHED) {
            val key = ReplyDraftKey(serverConfigurationService.host.first(), targetPostId)
            if (activeDraftKey == null && _postId.value == targetPostId) activeDraftKey = key
            updateReplyDraft(key, text)
        }
    }

    private fun reconcileDraft(key: ReplyDraftKey, stored: StoredReplyDraft) {
        // Storage changes to the same body must keep the user's current caret and IME state.
        val text = draftTextByKey[key]?.takeIf { it.text == stored.text } ?: TextFieldValue(stored.text)
        draftTextByKey[key] = text
        draftRevisionByKey[key] = stored.revision
        if (activeDraftKey == key) newMessageText.value = text
    }

    private fun updateReplyDraft(key: ReplyDraftKey, text: TextFieldValue) {
        val previousBody = draftTextByKey[key]?.text
        draftTextByKey[key] = text
        if (activeDraftKey == key) newMessageText.value = text
        if (previousBody == text.text) return

        val draft = StoredReplyDraft(text.text, UUID.randomUUID().toString())
        draftRevisionByKey[key] = draft.revision
        dirtyDraftRevisions[key] = requireNotNull(draft.revision)
        // These finite writes must survive navigation and ViewModel disposal. There is no debounce
        // window in which the final keystroke exists only in a canceled UI scope.
        pendingDraftWrites[key] = viewModelScope.launch(
            coroutineContext + NonCancellable, start = CoroutineStart.UNDISPATCHED
        ) {
            val serverPostId = getPostId(key.postId)
            val token = sessionToken() ?: return@launch
            replyDraftStorageMutex.withLock {
                if (draftRevisionByKey[key] != draft.revision) return@withLock
                // The session ended in the meantime, its draft must not be written for another one.
                val isStored = replyTextStorageService.updateStoredReplyDraft(
                    token, key.serverHost, courseId, conversationId, serverPostId, draft
                )
                if (!isStored) return@withLock
                val current = replyTextStorageService.observeStoredReplyDraft(
                    key.serverHost, courseId, conversationId, serverPostId
                ).first()
                if (dirtyDraftRevisions[key] == draft.revision) {
                    dirtyDraftRevisions.remove(key)
                    reconcileDraft(key, current)
                }
            }
        }
    }

    override fun captureAttachmentTarget(): (String) -> Unit {
        val targetPostId = _postId.value
        val storageContext = viewModelScope.async(coroutineContext, start = CoroutineStart.UNDISPATCHED) {
            ReplyDraftKey(serverConfigurationService.host.first(), targetPostId)
        }

        return { markdown ->
            viewModelScope.launch(coroutineContext) {
                val key = storageContext.await()
                val revisionBeforeRead = draftRevisionByKey[key]
                val stored = replyTextStorageService.observeStoredReplyDraft(
                    key.serverHost, courseId, conversationId, getPostId(key.postId)
                ).first()
                replyDraftStorageMutex.withLock {
                    // Recheck after the storage read and lock acquisition; both may suspend.
                    if (!dirtyDraftRevisions.containsKey(key) && draftRevisionByKey[key] == revisionBeforeRead) {
                        reconcileDraft(key, stored)
                    }
                    val latestText = draftTextByKey[key] ?: TextFieldValue(stored.text)
                    updateReplyDraft(key, MarkdownEditEngine.insertMarkup(latestText, markdown))
                }
            }
        }
    }

    private fun IBasePost.getAsAffectedPost(): MetisModificationService.AffectedPost? {
        val sPostId = serverPostId ?: return null

        return when (this) {
            is AnswerPost -> MetisModificationService.AffectedPost.Answer(sPostId)
            is IAnswerPost -> MetisModificationService.AffectedPost.Answer(sPostId)
            is StandalonePost -> MetisModificationService.AffectedPost.Standalone(sPostId)
            is IStandalonePost -> MetisModificationService.AffectedPost.Standalone(sPostId)
            is SavedPost -> null
            is ISavedPost -> null
        }
    }

    private suspend fun loadConversation(): Conversation? {
        return conversationService.getConversation(
            courseId = metisContext.courseId,
            conversationId = metisContext.conversationId,
            authToken = accountService.authToken.first(),
            serverUrl = serverConfigurationService.serverUrl.first()
        ).orNull()
    }

    private fun captureReplyForSend(): SentReplyDraft {
        val targetPostId = _postId.value
        val key = activeDraftKey?.takeIf { it.postId == targetPostId }
        return SentReplyDraft(
            key = key,
            postId = targetPostId,
            draft = StoredReplyDraft(newMessageText.value.text, key?.let(draftRevisionByKey::get)),
            pendingWrite = key?.let(pendingDraftWrites::get)
        )
    }

    private suspend fun finishAcceptedSend(sent: SentReplyDraft, token: SessionToken) {
        val key = sent.key ?: return
        sent.pendingWrite?.join()
        replyDraftStorageMutex.withLock {
            val remaining = replyTextStorageService.clearStoredReplyDraftAfterSend(
                token, key.serverHost, courseId, conversationId, getPostId(sent.postId), sent.draft
            ) ?: return@withLock
            // New input, including a change away and back to the same body, owns a new revision.
            if (!dirtyDraftRevisions.containsKey(key) && draftRevisionByKey[key] == sent.draft.revision &&
                draftTextByKey[key]?.text == sent.draft.text
            ) reconcileDraft(key, remaining)
        }
    }

    private suspend fun getPostId(postId: StandalonePostId? = _postId.value): Long? =
        when (postId) {
            is StandalonePostId.ClientSideId -> metisStorageService.getStandalonePost(postId.clientSideId)
                .filterNotNull().first().serverPostId

            is StandalonePostId.ServerSideId -> postId.serverSidePostId
            null -> null
        }

    /**
     * The composer is only cleared if the post was accepted, i.e. enqueued for the session of this conversation.
     */
    fun createPost(): MetisModificationTask {
        val sent = captureReplyForSend()
        return viewModelScope.async(coroutineContext, start = CoroutineStart.UNDISPATCHED) {
            // An accepted post always clears its draft, also when the sending is cancelled in the meantime.
            withContext(NonCancellable) {
                val token = sessionToken() ?: return@withContext MetisModificationFailure.CREATE_POST
                val isAccepted = createPostService.createPost(token, courseId, conversationId, sent.draft.text)
                if (!isAccepted) return@withContext MetisModificationFailure.CREATE_POST

                finishAcceptedSend(sent, token)
                null
            }
        }
    }

    fun retryCreatePost(standalonePostId: StandalonePostId) {
        viewModelScope.launch(coroutineContext) {
            val clientSidePostId = when (standalonePostId) {
                is StandalonePostId.ClientSideId -> standalonePostId.clientSideId
                is StandalonePostId.ServerSideId -> metisStorageService.getClientSidePostId(
                    serverConfigurationService.host.first(),
                    standalonePostId.serverSidePostId,
                    postingType = BasePostingEntity.PostingType.STANDALONE
                )
            } ?: return@launch

            val post =
                metisStorageService.getStandalonePost(clientSidePostId).first() ?: return@launch
            val token = sessionToken() ?: return@launch

            createPostService.retryCreatePost(
                token = token,
                courseId = courseId,
                conversationId = conversationId,
                clientSidePostId = clientSidePostId,
                content = post.content
            )
        }
    }

    fun createAnswerPost(): MetisModificationTask {
        val sent = captureReplyForSend()
        return viewModelScope.async(coroutineContext) {
            val serverSideParentPostId =
                getPostId(sent.postId) ?: return@async MetisModificationFailure.CREATE_POST

            // The composer is only cleared if the answer was accepted, see createPost.
            withContext(NonCancellable) {
                val token = sessionToken() ?: return@withContext MetisModificationFailure.CREATE_POST
                val isAccepted = createPostService.createAnswerPost(
                    token,
                    courseId,
                    conversationId,
                    serverSideParentPostId,
                    sent.draft.text
                )
                if (!isAccepted) return@withContext MetisModificationFailure.CREATE_POST

                finishAcceptedSend(sent, token)
                null
            }
        }
    }

    fun retryCreateAnswerPost(clientPostId: String, content: String) {
        viewModelScope.launch(coroutineContext) {
            val serverSideParentPostId = getPostId() ?: return@launch
            val token = sessionToken() ?: return@launch

            createPostService.retryCreateAnswerPost(
                token = token,
                courseId = courseId,
                conversationId = conversationId,
                clientSidePostId = clientPostId,
                parentPostId = serverSideParentPostId,
                content = content
            )
        }
    }

    fun requestThreadReplyFocus(postId: StandalonePostId) {
        _threadReplyFocusPostId.value = postId
    }

    fun clearThreadReplyFocus() {
        _threadReplyFocusPostId.value = null
    }

    fun updateOpenedThread(newPostId: StandalonePostId?) {
        // A focus request only applies to the thread it was made for.
        if (_threadReplyFocusPostId.value != newPostId) clearThreadReplyFocus()

        val previousPostId = _postId.value
        if (previousPostId == newPostId) return

        val nextKey = activeDraftKey?.copy(postId = newPostId)
        activeDraftKey = nextKey
        _postId.value = newPostId
        newMessageText.value = nextKey?.let(draftTextByKey::get) ?: TextFieldValue()
    }

    fun onFileSelected(
        uri: Uri,
        context: Context,
        onAppendMarkdown: (String) -> Unit
    ) {
        uploadFileOrImage(
            context = context,
            fileUri = uri,
            onAppendMarkdown = onAppendMarkdown
        )
    }

    private fun uploadFileOrImage(
        context: Context,
        fileUri: Uri,
        onAppendMarkdown: (String) -> Unit
    ) {
        viewModelScope.launch(coroutineContext, start = CoroutineStart.UNDISPATCHED) {
            try {
                val uploadServerUrl = serverConfigurationService.serverUrl.first()
                val uploadAuthToken = accountService.authToken.first()
                val upload = withContext(Dispatchers.IO) {
                    UploadContentReader.read(context.contentResolver, fileUri)
                }
                val fileName = upload.fileName

                val response = metisModificationService.uploadFileOrImage(
                    context = metisContext,
                    fileBytes = upload.bytes,
                    fileName = fileName,
                    serverUrl = uploadServerUrl,
                    authToken = uploadAuthToken
                )

                when (response) {
                    is NetworkResponse.Response -> {
                        val fileUploadResponse = response.data
                        val filePath = fileUploadResponse.path
                            ?.let { if (it.startsWith("/")) it.substring(1) else it }
                            ?: throw IllegalArgumentException(
                                getString(
                                    context,
                                    R.string.conversation_vm_file_upload_failed
                                )
                            )

                        val transformer = PostArtemisMarkdownTransformer(
                            serverUrl = uploadServerUrl,
                            courseId = metisContext.courseId
                        )

                        val markdown: String = transformer.transformFileUploadMessageMarkdown(
                            isImage = isImage(fileName),
                            fileName = fileName,
                            filePath = filePath
                        )
                        onAppendMarkdown(markdown)
                    }

                    else -> {
                        throw IllegalArgumentException(
                            getString(
                                context,
                                R.string.conversation_vm_file_upload_failed
                            ))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    val message = getString(context, if (e is UploadContentTooLargeException) {
                        R.string.conversation_vm_file_size_exceed
                    } else R.string.conversation_vm_file_upload_failed)
                    Toast.makeText(
                        context,
                        message,
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }

}
