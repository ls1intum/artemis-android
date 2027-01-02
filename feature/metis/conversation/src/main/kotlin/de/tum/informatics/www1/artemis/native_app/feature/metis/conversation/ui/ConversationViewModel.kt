package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CancellationException
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload.SharedFileReader
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload.UnsupportedSharedFileException
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload.UploadContent
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload.UploadContentReader
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.upload.UploadContentTooLargeException
import android.widget.Toast
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.text.TextRange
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
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.ArtemisShareLink
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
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
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.allowsTopLevelMessages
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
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
    private val sessionGate: SessionGate,
    private val pendingConversationShares: PendingConversationShares,
    private val applicationContext: Context,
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
        conversationService = conversationService,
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

    /**
     * The latest accepted send of each top-level draft, which completes once the draft was cleared after it.
     */
    private val acceptedTopLevelSends = mutableMapOf<ReplyDraftKey, Job>()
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

        // Content shared from another app to this conversation, both when the share opens the conversation and while it
        // is open already.
        viewModelScope.launch(coroutineContext) {
            val token = sessionToken() ?: return@launch
            serverConfigurationService.host
                .flatMapLatest { host ->
                    val shareKey = PendingConversationShares.Key(host, courseId, conversationId)
                    pendingConversationShares.state.map { state ->
                        shareKey.takeIf { pendingConversationShares.isWaitingFor(state, it, token) }
                    }
                }
                .filterNotNull()
                .collect { shareKey -> consumeShares(shareKey, token) }
        }
    }

    /**
     * Appends everything shared to the conversation to its top-level draft, one share after the other, once the
     * conversation is loaded. Until then a share stays in the queue, also if loading fails: it may succeed later, here or
     * on another screen of the conversation. A share is dropped if the user may not post in the conversation, who is told
     * so, or if the session of the share has ended. Nothing is sent, the user decides about the draft.
     */
    private suspend fun consumeShares(shareKey: PendingConversationShares.Key, token: SessionToken) {
        val draftKey = ReplyDraftKey(shareKey.serverHost, null)
        while (true) {
            // Read again for every share, the conversation may have been archived during the upload before.
            val loaded = conversation.filterSuccess().first()
            // The append before finishes even if the view model is cancelled, the next share then stays in the queue.
            currentCoroutineContext().ensureActive()
            val entry = pendingConversationShares.take(shareKey, token) ?: return
            if (!loaded.allowsTopLevelMessages()) {
                showShareMessage(entry) { getString(applicationContext, R.string.share_not_allowed) }
                continue
            }
            if (entry.text.isNotEmpty()) {
                val result = appendSharedText(draftKey, entry)
                if (result == AppendResult.INVALIDATED) continue
                // With files, their message tells that the draft is full.
                if (result == AppendResult.NOT_FITTING && entry.files.isEmpty()) {
                    showShareMessage(entry) { getString(applicationContext, R.string.share_files_draft_full) }
                }
            }
            if (entry.files.isNotEmpty()) uploadSharedFiles(draftKey, entry)
        }
    }

    /**
     * Appends the shared text to the draft. A text that is nothing but a link to an exercise, a lecture, an FAQ or a
     * channel of this course on the server of the share becomes the reference that the composer's picker inserts. If
     * the reference is not found in time or does not fit the draft as a whole, the link is appended as it is.
     * Taken from the queue, the text reaches the draft even if the user leaves the conversation meanwhile.
     */
    private suspend fun appendSharedText(key: ReplyDraftKey, entry: PendingConversationShares.Entry): AppendResult {
        val target = ArtemisShareLink.parse(entry.text, entry.token.serverUrl)?.takeIf { it.courseId == courseId }
        val reference = try {
            target?.let { autoCompletionUseCase.resolveReference(it) }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                appendShared(key, entry) { draft -> PendingConversationShares.appendToDraft(draft, entry.text) }
            }
            // The files that came along with the text are not uploaded anymore.
            if (entry.files.isNotEmpty()) showShareMessage(entry) { sharedFilesMessage(entry, emptyList(), isLeft = true) }
            throw e
        }
        return withContext(NonCancellable) {
            appendShared(key, entry) { draft ->
                reference?.let { PendingConversationShares.appendWholeToDraft(draft, it) }
                    ?: PendingConversationShares.appendToDraft(draft, entry.text)
            }
        }
    }

    /**
     * Uploads the images and PDFs one after the other, in the order of the share, like attachments of the composer and
     * appends the markdown of each to the draft. A file that fails leaves the draft as it is and does not stop the next
     * one; a full draft or a lost permission stops the rest. So does leaving the conversation, as the user could not see
     * anymore what is added. The user is told about what was not added, nothing is shown once the login of the share has
     * ended.
     */
    private suspend fun uploadSharedFiles(key: ReplyDraftKey, entry: PendingConversationShares.Entry) {
        val outcomes = mutableListOf<SharedFileOutcome>()
        try {
            for (file in entry.files) {
                val outcome = uploadSharedFile(key, entry, file)
                if (outcome == SharedFileOutcome.Invalidated) return
                outcomes += outcome
                if (outcome.isStoppingShare) break
            }
        } catch (e: CancellationException) {
            showShareMessage(entry) { sharedFilesMessage(entry, outcomes, isLeft = true) }
            throw e
        }
        showShareMessage(entry) { sharedFilesMessage(entry, outcomes) }
    }

    /**
     * Shows the message also if the user leaves the conversation meanwhile, but not once the login of the share has ended.
     * @param message null if there is nothing to tell.
     */
    private suspend fun showShareMessage(entry: PendingConversationShares.Entry, message: () -> String?) {
        withContext(NonCancellable) {
            val text = message() ?: return@withContext
            withContext(Dispatchers.Main) {
                // Checked on the main thread right before showing, as a logout may happen while the toast waits for it.
                if (currentLogin(entry) == null) return@withContext
                Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
            }
        }
    }

    /**
     * Every step that suspends is followed by a check of the login, so that nothing of the share reaches the server or
     * the draft once the login of the share has ended.
     */
    private suspend fun uploadSharedFile(
        key: ReplyDraftKey,
        entry: PendingConversationShares.Entry,
        file: Uri
    ): SharedFileOutcome {
        val upload = try {
            withContext(Dispatchers.IO) {
                SharedFileReader.read(applicationContext.contentResolver, file)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return if (currentLogin(entry) == null) SharedFileOutcome.Invalidated else SharedFileOutcome.Failed(failureReason(e))
        }
        val login = currentLogin(entry) ?: return SharedFileOutcome.Invalidated

        // The loaded conversation is not updated reliably, the server knows whether the user may still post.
        val fetched = try {
            conversationService.getConversation(courseId, conversationId, login.authToken, entry.token.serverUrl).orNull()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        if (currentLogin(entry) == null) return SharedFileOutcome.Invalidated
        if (fetched == null) return SharedFileOutcome.PermissionUnverified
        if (!fetched.allowsTopLevelMessages()) return SharedFileOutcome.PermissionLost

        val markdown = try {
            uploadAsMarkdown(applicationContext, upload, entry.token.serverUrl, login.authToken)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return if (currentLogin(entry) == null) SharedFileOutcome.Invalidated else SharedFileOutcome.Failed(failureReason(e))
        }
        val result = withContext(NonCancellable) {
            appendShared(key, entry) { draft -> PendingConversationShares.appendWholeToDraft(draft, markdown) }
        }
        return when (result) {
            AppendResult.APPENDED -> SharedFileOutcome.Appended
            AppendResult.NOT_FITTING -> SharedFileOutcome.DraftFull
            AppendResult.INVALIDATED -> SharedFileOutcome.Invalidated
        }
    }

    /**
     * A share with one file is reported as before, a share with several files in one message.
     * @param isLeft whether the user left the conversation before the files without an outcome were added.
     * @return null if there is nothing to tell.
     */
    private fun sharedFilesMessage(
        entry: PendingConversationShares.Entry,
        outcomes: List<SharedFileOutcome>,
        isLeft: Boolean = false
    ): String? {
        val failures = outcomes.filter { it != SharedFileOutcome.Appended }
        if (entry.files.size == 1 && !isLeft) {
            val failure = failures.singleOrNull() ?: return null
            val message = if (failure == SharedFileOutcome.DraftFull) R.string.conversation_vm_file_upload_failed else failure.message
            return getString(applicationContext, message)
        }

        // The files after one that stopped the share are not added either, for the same reason.
        val reasons = failures.map { it.message } + listOfNotNull(R.string.share_files_left.takeIf { isLeft })
        val skipped = entry.files.size - outcomes.size
        val notAdded = failures.size + skipped
        val parts = mutableListOf<String>()
        if (notAdded > 0) {
            parts += applicationContext.resources.getQuantityString(
                R.plurals.share_files_not_added, entry.files.size, notAdded, entry.files.size
            )
            reasons.distinct().singleOrNull()?.let { parts += getString(applicationContext, it) }
        }
        if (entry.isCut) {
            val maxFiles = PendingConversationShares.MAX_FILES_PER_SHARE
            parts += applicationContext.resources.getQuantityString(R.plurals.share_files_cut, maxFiles, maxFiles)
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(separator = " ")
    }

    private fun failureReason(failure: Exception): SharedFileFailure = when (failure) {
        is UploadContentTooLargeException -> SharedFileFailure.TOO_LARGE
        is UnsupportedSharedFileException -> SharedFileFailure.UNSUPPORTED
        else -> SharedFileFailure.UPLOAD_FAILED
    }

    /**
     * @return the current session if [entry] was shared in it, with its latest credentials, null if it has ended.
     */
    private fun currentLogin(entry: PendingConversationShares.Entry): SessionSnapshot? =
        sessionGate.currentSnapshot()?.takeIf { session ->
            session.token == entry.token && pendingConversationShares.isCurrentGeneration(entry)
        }

    /**
     * The same path as an attachment, so that typed input and pending writes keep their order.
     * @param combine the draft with the shared content, null if the content does not fit.
     */
    private suspend fun appendShared(
        key: ReplyDraftKey,
        entry: PendingConversationShares.Entry,
        combine: (draft: String) -> String?
    ): AppendResult {
        while (true) {
            // A send accepted before clears its draft first, the shared content must not bring the sent text back.
            acceptedTopLevelSends[key]?.join()
            val revisionBeforeRead = draftRevisionByKey[key]
            // While a write is pending, the storage still holds the draft before it, and the input is newer.
            val isDirtyBeforeRead = dirtyDraftRevisions.containsKey(key)
            val stored = replyTextStorageService.observeStoredReplyDraft(
                key.serverHost, courseId, conversationId, null
            ).first()
            val result = replyDraftStorageMutex.withLock {
                if (acceptedTopLevelSends[key]?.isActive == true) return@withLock null
                // Checked last, so that no other login signs in before the draft changes.
                if (currentLogin(entry) == null) return@withLock AppendResult.INVALIDATED

                val isUnchanged = !dirtyDraftRevisions.containsKey(key) && draftRevisionByKey[key] == revisionBeforeRead
                if (!isDirtyBeforeRead && isUnchanged) reconcileDraft(key, stored)
                val latestText = draftTextByKey[key] ?: TextFieldValue(stored.text)
                val combined = combine(latestText.text) ?: return@withLock AppendResult.NOT_FITTING
                updateReplyDraft(key, TextFieldValue(combined, TextRange(combined.length)))
                AppendResult.APPENDED
            }
            if (result != null) return result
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
        val finished = viewModelScope.async(coroutineContext, start = CoroutineStart.UNDISPATCHED) {
            // An accepted post always clears its draft, also when the sending is cancelled in the meantime.
            withContext(NonCancellable) {
                val token = sessionToken() ?: return@withContext MetisModificationFailure.CREATE_POST
                val isAccepted = createPostService.createPost(token, courseId, conversationId, sent.draft.text)
                if (!isAccepted) return@withContext MetisModificationFailure.CREATE_POST

                finishAcceptedSend(sent, token)
                null
            }
        }
        sent.key?.let { key -> acceptedTopLevelSends[key] = finished }
        return finished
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
                onAppendMarkdown(uploadAsMarkdown(context, upload, uploadServerUrl, uploadAuthToken))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                showUploadFailure(context, uploadFailureMessage(e))
            }
        }
    }

    /**
     * Uploads the content to the conversation.
     * @return the markdown that shows or links the uploaded file.
     */
    private suspend fun uploadAsMarkdown(
        context: Context,
        upload: UploadContent,
        serverUrl: String,
        authToken: String
    ): String {
        val fileName = upload.fileName
        val response = metisModificationService.uploadFileOrImage(
            context = metisContext,
            fileBytes = upload.bytes,
            fileName = fileName,
            serverUrl = serverUrl,
            authToken = authToken
        )
        val filePath = (response as? NetworkResponse.Response)?.data?.path?.removePrefix("/")
            ?: throw IllegalArgumentException(getString(context, R.string.conversation_vm_file_upload_failed))

        return PostArtemisMarkdownTransformer(
            serverUrl = serverUrl,
            courseId = metisContext.courseId
        ).transformFileUploadMessageMarkdown(
            isImage = isImage(fileName),
            fileName = fileName,
            filePath = filePath
        )
    }

    private fun uploadFailureMessage(failure: Exception): Int = when (failure) {
        is UploadContentTooLargeException -> R.string.conversation_vm_file_size_exceed
        is UnsupportedSharedFileException -> R.string.conversation_vm_file_type_unsupported
        else -> R.string.conversation_vm_file_upload_failed
    }

    private suspend fun showUploadFailure(context: Context, message: Int) {
        withContext(Dispatchers.Main) {
            Toast.makeText(context, getString(context, message), Toast.LENGTH_SHORT).show()
        }
    }
}

private enum class AppendResult {
    APPENDED,
    NOT_FITTING,
    INVALIDATED
}

private enum class SharedFileFailure(val message: Int) {
    TOO_LARGE(R.string.conversation_vm_file_size_exceed),
    UNSUPPORTED(R.string.conversation_vm_file_type_unsupported),
    UPLOAD_FAILED(R.string.conversation_vm_file_upload_failed)
}

/**
 * How one file of a share ended.
 */
private sealed interface SharedFileOutcome {

    /**
     * The text that names the reason why the file was not added.
     */
    val message: Int
        get() = R.string.conversation_vm_file_upload_failed

    /**
     * Whether the files after this one are skipped.
     */
    val isStoppingShare: Boolean
        get() = false

    data object Appended : SharedFileOutcome

    data class Failed(val reason: SharedFileFailure) : SharedFileOutcome {
        override val message: Int
            get() = reason.message
    }

    /**
     * Uploaded, but the markdown does not fit the draft. The rest is not uploaded in vain.
     */
    data object DraftFull : SharedFileOutcome {
        override val message: Int
            get() = R.string.share_files_draft_full
        override val isStoppingShare: Boolean
            get() = true
    }

    /**
     * The server says that the user may no longer post in the conversation.
     */
    data object PermissionLost : SharedFileOutcome {
        override val message: Int
            get() = R.string.share_files_permission_lost
        override val isStoppingShare: Boolean
            get() = true
    }

    /**
     * The server could not be asked whether the user may still post in the conversation.
     */
    data object PermissionUnverified : SharedFileOutcome {
        override val isStoppingShare: Boolean
            get() = true
    }

    /**
     * The login of the share has ended, the user who is signed in now did not share the file.
     */
    data object Invalidated : SharedFileOutcome
}
