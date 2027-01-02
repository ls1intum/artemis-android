package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview

import android.app.Activity
import android.app.Application
import android.util.Log
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.CurrentActivityListener
import de.tum.informatics.www1.artemis.native_app.core.common.flatMapLatest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.DataState.Success
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.keepSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.onFailure
import de.tum.informatics.www1.artemis.native_app.core.data.onSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.AppForegroundProvider
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.device.returnsToForeground
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.ChannelService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationCollections
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationsOverviewSection
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.util.ConversationCollectionInitUtil
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.util.ConversationOverviewUtils
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisPostDTO
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationReadDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.subscribeToConversationReads
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.subscribeToConversationUpdates
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.subscribeToPostUpdates
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.MetisViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.connection.notConnectedBannerVisible
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContextReporter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration.Companion.seconds


private const val TAG = "ConversationOverviewViewModel"

/**
 * How many of the newest messages are searched for a message of someone else when marking a conversation as unread.
 */
private const val MARK_AS_UNREAD_MESSAGE_COUNT = 50

class ConversationOverviewViewModel(
    currentActivityListener: CurrentActivityListener?,
    val courseId: Long,
    private val conversationService: ConversationService,
    private val channelService: ChannelService,
    private val serverConfigurationService: ServerConfigurationService,
    private val accountService: AccountService,
    private val conversationPreferenceService: ConversationPreferenceService,
    private val conversationNotificationRemover: ConversationNotificationRemover,
    websocketProvider: WebsocketProvider,
    networkStatusProvider: NetworkStatusProvider,
    appForegroundProvider: AppForegroundProvider,
    accountDataService: AccountDataService,
    courseService: CourseService,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : MetisViewModel(
    courseService,
    accountDataService,
    networkStatusProvider,
    websocketProvider,
    coroutineContext,
    courseId
) {

    constructor(
        application: Application,
        courseId: Long,
        conversationService: ConversationService,
        channelService: ChannelService,
        serverConfigurationService: ServerConfigurationService,
        accountService: AccountService,
        conversationPreferenceService: ConversationPreferenceService,
        conversationNotificationRemover: ConversationNotificationRemover,
        websocketProvider: WebsocketProvider,
        networkStatusProvider: NetworkStatusProvider,
        appForegroundProvider: AppForegroundProvider,
        accountDataService: AccountDataService,
        courseService: CourseService,
        coroutineContext: CoroutineContext = EmptyCoroutineContext
    ) : this(
        application as? CurrentActivityListener,
        courseId,
        conversationService,
        channelService,
        serverConfigurationService,
        accountService,
        conversationPreferenceService,
        conversationNotificationRemover,
        websocketProvider,
        networkStatusProvider,
        appForegroundProvider,
        accountDataService,
        courseService,
        coroutineContext
    )

    private val currentActivity: Flow<Activity?> =
        currentActivityListener?.currentActivity ?: flowOf(null)

    /**
     * The metis contexts that are currently visible. Used to check if we have to increase the unread messages count on a conversation.
     */
    private val visibleMetisContexts: StateFlow<List<VisibleMetisContext>> = currentActivity
        .filterIsInstance<VisibleMetisContextReporter?>()
        .flatMapLatest { visibleMetisContextReporter ->
            visibleMetisContextReporter?.visibleMetisContexts ?: flowOf(emptyList())
        }
        .flowOn(coroutineContext)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _currentFilter =
        MutableStateFlow<ConversationOverviewUtils.ConversationFilter>(ConversationOverviewUtils.ConversationFilter.All)
    val currentFilter: StateFlow<ConversationOverviewUtils.ConversationFilter> = _currentFilter

    private val _scrollPosition = MutableStateFlow(0)
    val scrollPosition: StateFlow<Int> = _scrollPosition

    private val conversationUpdates: Flow<ConversationWebsocketDto> = clientId
        .filterSuccess()
        .flatMapLatest { userId ->
            websocketProvider.subscribeToConversationUpdates(userId, courseId)
        }
        .flowOn(coroutineContext)
        .shareIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(stopTimeout = 5.seconds),
            replay = 0
        )

    private val postUpdates: Flow<MetisPostDTO> = clientId
        .filterSuccess()
        .flatMapLatest { userId ->
            websocketProvider.subscribeToPostUpdates(courseId, userId)
        }
        .flowOn(coroutineContext)
        .shareIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(stopTimeout = 5.seconds),
            replay = 0
        )

    /**
     * Conversations the user has read, also on another device or in the browser.
     */
    private val conversationReads: Flow<ConversationReadDto> = clientId
        .filterSuccess()
        .flatMapLatest { userId ->
            websocketProvider.subscribeToConversationReads(userId, courseId)
        }
        .flowOn(coroutineContext)
        .shareIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(stopTimeout = 5.seconds),
            replay = 0
        )

    init {
        // Removing the notifications of conversations read elsewhere is collected on its own, so that a slow removal
        // never holds up the conversation updates.
        viewModelScope.launch(coroutineContext) {
            conversationReads
                .buffer(Channel.UNLIMITED)
                .collect { conversationRead ->
                    conversationRead.conversationIds.forEach { conversationId ->
                        conversationNotificationRemover.removeConversationNotifications(courseId, conversationId)
                    }
                }
        }
    }

    private val manualConversationUpdates = MutableSharedFlow<MarkMessagesRead>()

    /**
     * Updates may have been missed while the websocket was disconnected or the app was in the background.
     */
    private val silentReloadRequests: Flow<Unit> = merge(
        websocketProvider.connectionState.reconnects(),
        appForegroundProvider.returnsToForeground()
    )

    private val loadRequestIds = AtomicLong()

    private val silentReloadStarts = MutableSharedFlow<SilentReloadStarted>()

    /**
     * Conversations as loaded from the server. The first load, explicit reloads, server or account changes and
     * silent reloads share one cancellation boundary, so a newer request always cancels an older one.
     */
    private val loadedConversations: StateFlow<ConversationsLoad> =
        flatMapLatest(
            serverConfigurationService.serverUrl,
            accountService.authToken
        ) { serverUrl, authToken ->
            val hasLoaded = AtomicBoolean(false)

            merge(
                requestReload.map { LoadMode.EXPLICIT },
                silentReloadRequests.map { LoadMode.SILENT }
            )
                .onStart { emit(LoadMode.EXPLICIT) }
                .flatMapLatest { requestedMode ->
                    // Without loaded conversations there is nothing to keep, so the load shows its states.
                    val mode = if (hasLoaded.get()) requestedMode else LoadMode.EXPLICIT
                    val requestId = loadRequestIds.incrementAndGet()
                    val load = retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                        conversationService.getConversations(courseId, authToken, serverUrl)
                    }

                    // A silent reload emits only its success. Until then, the live updates keep applying
                    // to the last loaded conversations, and a failure keeps them.
                    (if (mode == LoadMode.SILENT) {
                        load.keepSuccess().onStart { silentReloadStarts.emit(SilentReloadStarted) }
                    } else load)
                        .map { state -> ConversationsLoad(requestId, mode, state) }
                }
                .onEach { load -> hasLoaded.set(load.state is Success) }
        }
            .stateIn(
                viewModelScope + coroutineContext,
                SharingStarted.Eagerly,
                ConversationsLoad(requestId = 0, mode = LoadMode.EXPLICIT, state = DataState.Loading())
            )

    /**
     * Conversations of the server updates by the websocket. One reducer, alive as long as the view model, takes the
     * list results and all updates in the order they arrived, so that no update is lost when a reload starts.
     */
    private val updatedConversations: StateFlow<DataState<List<Conversation>>> =
        merge(
            loadedConversations.map { load -> ConversationsLoaded(load.state, load.mode == LoadMode.SILENT) },
            silentReloadStarts,
            manualConversationUpdates,
            conversationUpdates.map(::ServerSentConversationUpdate),
            conversationReads.map(::ServerSentConversationsRead),
            postUpdates.map(::ServerSentPostUpdate)
        )
            .buffer(Channel.UNLIMITED)
            .reduceConversationUpdates()
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    private val unresolvedChannels: StateFlow<DataState<List<Conversation>>> =
        loadedConversations.flatMapLatest { load ->
            when (val conversations = load.state) {
                is Success -> {
                    val channelIds = conversations.data.filterIsInstance<ChannelChat>()
                        .filter { channel -> !channel.isAnnouncementChannel && channel.isCourseWide }
                        .map { it.id }

                    val unresolvedChannels = retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                        channelService.getUnresolvedChannels(
                            channelIds
                        )
                    }
                    // During a silent reload, keep showing the last unresolved channels until the new ones are loaded.
                    if (load.mode == LoadMode.SILENT) unresolvedChannels.keepSuccess() else unresolvedChannels
                }
                is DataState.Loading -> flowOf(DataState.Loading())
                is DataState.Failure -> flowOf(DataState.Failure(conversations.throwable))
            }
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, DataState.Loading())

    private val recentConversations: StateFlow<DataState<List<Conversation>>> =
        combine(updatedConversations, course) { conversationsDataState, courseDataState ->
            when {
                conversationsDataState is Success && courseDataState is Success -> {
                    Success(conversationsDataState.data.filter { conversation ->
                        ConversationOverviewUtils.isRecent(conversation, courseDataState.data)
                    })
                }
                conversationsDataState is DataState.Loading || courseDataState is DataState.Loading -> {
                    DataState.Loading()
                }
                else -> {
                    DataState.Failure(
                        IllegalStateException("Failed to load recent conversations: $conversationsDataState")
                    )
                }
            }
        }.stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, DataState.Loading())

    val isNotConnectedBannerVisible: StateFlow<Boolean> =
        websocketProvider
            .isConnected
            .notConnectedBannerVisible()
            .flowOn(coroutineContext)
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val currentPreferences: Flow<ConversationPreferenceService.Preferences> =
        serverConfigurationService
            .serverUrl
            .flatMapLatest { serverUrl ->
                conversationPreferenceService.getPreferences(serverUrl, courseId)
            }
            .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 1)

    private val isFiltering: StateFlow<Boolean> = query
        .map { it.isNotBlank() }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)


    private val conversationsAsCollections: StateFlow<DataState<ConversationCollections>> =
        combine(
            updatedConversations,
            currentPreferences,
            isFiltering
        ) { conversationsDataState, preferences, filterActive ->
            conversationsDataState.bind { conversations ->
                ConversationCollectionInitUtil.fromConversationList(
                    conversations = conversations,
                    preferences = preferences,
                    filterActive = filterActive
                )
            }
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)


    /**
     * Holds the latest conversations we could successfully load.
     */
    private val latestConversations: StateFlow<DataState<ConversationCollections>> =
        conversationsAsCollections
            .transformWhile { conversationsAsCollections ->
                emit(conversationsAsCollections)
                conversationsAsCollections !is Success
            }
            // After we have received our first success, we only take winners
            .onCompletion {
                emitAll(
                    conversationsAsCollections.keepSuccess()
                )
            }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    val conversations: StateFlow<DataState<ConversationCollections>> =
        combine(
            latestConversations,
            unresolvedChannels,
            recentConversations,
            query,
            currentFilter
        ) { latestConversationsDataState, unresolvedChannels, recentConversations, query, filter ->
            latestConversationsDataState.bind { latestConversations ->
                var filteredConversations = latestConversations

                filteredConversations = when (filter) {
                    ConversationOverviewUtils.ConversationFilter.Unread -> filteredConversations.filterUnread()
                    ConversationOverviewUtils.ConversationFilter.Recent -> {
                        recentConversations.orNull()?.let {
                            filteredConversations.filterRecent(it)
                        } ?: filteredConversations
                    }
                    ConversationOverviewUtils.ConversationFilter.Unresolved -> {
                        filteredConversations.filterUnresolved(
                            unresolvedChannels.orNull() ?: emptyList()
                        )
                    }
                    else -> filteredConversations
                }

                if (query.isNotBlank()) {
                    filteredConversations = filteredConversations.filtered(query)
                }
                filteredConversations
            }
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    private val _isDisplayingErrorDialog = MutableStateFlow(false)
    val isDisplayingErrorDialog: StateFlow<Boolean> = _isDisplayingErrorDialog

    private val isMarkingAsUnread = AtomicBoolean(false)

    private val _markAsUnreadError = MutableStateFlow<MarkAsUnreadError?>(null)
    val markAsUnreadError: StateFlow<MarkAsUnreadError?> = _markAsUnreadError

    val availableFilters: StateFlow<List<ConversationOverviewUtils.ConversationFilter>> = combine(
        latestConversations,
        recentConversations,
        isAtLeastTutorInCourse
    ) { conversationsDataState, recentConversations, isAtLeastTutorInCourse ->
        val filters = mutableListOf<ConversationOverviewUtils.ConversationFilter>()

        conversationsDataState.bind { conversations ->
            // only tutors should see the unresolved filter
            if (isAtLeastTutorInCourse) filters.add(ConversationOverviewUtils.ConversationFilter.Unresolved)
            if (recentConversations.orNull()?.isNotEmpty() == true) filters.add(
                ConversationOverviewUtils.ConversationFilter.Recent
            )
            if (conversations.hasUnreadMessages()) filters.add(ConversationOverviewUtils.ConversationFilter.Unread)
            if (filters.isNotEmpty()) filters.add(ConversationOverviewUtils.ConversationFilter.All)

            filters.toList().reversed()
        }.orNull() ?: emptyList()
    }.debounce(200)
        .onEach { filters ->
            // if the current filter is not available anymore, we reset it to all
            if (filters.none { it.id == _currentFilter.value.id }) {
                onUpdateFilter(ConversationOverviewUtils.ConversationFilter.All)
            }
        }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, emptyList())

    private fun Flow<ConversationUpdate>.reduceConversationUpdates(): Flow<DataState<List<Conversation>>> =
        flow {
            // Null while no list is loaded, e.g. during the list request. Read events, and the new messages after
            // them, then wait in pendingReadSync, because the response may still carry the counts from before.
            // During a silent reload they are applied to the shown list and wait for the response as well.
            var shownConversations: MutableMap<Long, Conversation>? = null
            var isReloadingSilently = false
            val pendingReadSync = mutableListOf<PendingReadSync>()

            this@reduceConversationUpdates
                .collect { update ->
                    if (update is SilentReloadStarted) {
                        // The response covers everything that happened before its request.
                        pendingReadSync.clear()
                        isReloadingSilently = true
                        return@collect
                    }

                    if (update is ConversationsLoaded) {
                        // An explicit reload replaced the silent one, and its request started after these updates.
                        if (isReloadingSilently && !update.isSilentReload) pendingReadSync.clear()
                        isReloadingSilently = false
                        shownConversations = null
                        when (val loaded = update.conversations) {
                            is Success -> {
                                val loadedConversations = loaded.data.associateBy { it.id }.toMutableMap()
                                loadedConversations.applyReadSync(pendingReadSync)
                                pendingReadSync.clear()
                                shownConversations = loadedConversations
                                emit(Success(loadedConversations.values.toList()))
                            }

                            is DataState.Loading -> emit(DataState.Loading())
                            is DataState.Failure -> emit(DataState.Failure(loaded.throwable))
                        }
                        return@collect
                    }

                    val currentConversations = shownConversations ?: run {
                        recordPendingReadSync(pendingReadSync, update)
                        return@collect
                    }
                    if (isReloadingSilently) recordPendingReadSync(pendingReadSync, update)

                    if (update is ServerSentConversationsRead) {
                        update.update.conversationIds.forEach { conversationId ->
                            val readConversation = currentConversations[conversationId] ?: return@forEach
                            currentConversations[conversationId] = readConversation.withUnreadMessagesCount(0L)
                        }
                        emit(Success(currentConversations.values.toList()))
                        return@collect
                    }

                    val effect = ConversationOverviewUpdateReducer.effectOf(
                        update = update,
                        cachedConversations = currentConversations,
                        clientId = clientId.value.orNull(),
                        isConversationVisible = { conversationId ->
                            visibleMetisContexts.value.any { it.isInConversation(conversationId) }
                        }
                    )

                    when (effect) {
                        is ConversationOverviewEffect.Put -> {
                            currentConversations[effect.conversation.id] = effect.conversation
                        }

                        is ConversationOverviewEffect.Remove -> {
                            currentConversations.remove(effect.conversationId)
                        }

                        is ConversationOverviewEffect.MarkRead -> {
                            // The user is currently looking at the conversation in the UI
                            Log.d(
                                TAG,
                                "Conversation is visible, not increasing unread messages count"
                            )
                            conversationService.markConversationAsRead(
                                courseId,
                                effect.conversationId,
                                accountService.authToken.first(),
                                serverConfigurationService.serverUrl.first()
                            )
                            return@collect
                        }

                        ConversationOverviewEffect.Ignore -> return@collect
                    }

                    emit(Success(currentConversations.values.toList()))
                }
        }

    /**
     * Keeps [update] for the next loaded list.
     */
    private fun recordPendingReadSync(pendingReadSync: MutableList<PendingReadSync>, update: ConversationUpdate) {
        when (update) {
            is ServerSentConversationsRead -> pendingReadSync += PendingReadSync.Read(update.update.conversationIds)

            is ServerSentPostUpdate -> {
                val postUpdate = update.update
                if (postUpdate.action != MetisCrudAction.CREATE) return
                // The server never counts the user's own messages as unread, see ConversationOverviewUpdateReducer.
                val authorId = postUpdate.post.author?.id
                if (authorId != null && authorId == clientId.value.orNull()) return
                recordNewMessage(pendingReadSync, postUpdate.post.conversation?.id ?: return)
            }

            is ServerSentConversationUpdate -> {
                // A new reply counts like a new post.
                if (update.update.action != MetisCrudAction.NEW_MESSAGE) return
                recordNewMessage(pendingReadSync, update.update.conversation.id)
            }

            // Like before, other updates are covered by the next loaded list.
            else -> Unit
        }
    }

    private fun recordNewMessage(pendingReadSync: MutableList<PendingReadSync>, conversationId: Long) {
        // A message in a visible conversation is read at once.
        if (visibleMetisContexts.value.any { it.isInConversation(conversationId) }) return

        // Only messages after a pending read change the count, the loaded list already covers the others.
        val isReadPending =
            pendingReadSync.any { it is PendingReadSync.Read && conversationId in it.conversationIds }
        if (isReadPending) {
            pendingReadSync += PendingReadSync.NewMessage(conversationId)
        }
    }

    /**
     * Applies read events and the new messages after them, in the order they arrived.
     */
    private fun MutableMap<Long, Conversation>.applyReadSync(readSync: List<PendingReadSync>) {
        val readConversationIds = mutableSetOf<Long>()
        readSync.forEach { change ->
            when (change) {
                is PendingReadSync.Read -> change.conversationIds.forEach { conversationId ->
                    readConversationIds += conversationId
                    val conversation = this[conversationId] ?: return@forEach
                    this[conversationId] = conversation.withUnreadMessagesCount(0L)
                }

                is PendingReadSync.NewMessage -> {
                    if (change.conversationId !in readConversationIds) return@forEach
                    val conversation = this[change.conversationId] ?: return@forEach
                    this[change.conversationId] =
                        conversation.withUnreadMessagesCount((conversation.unreadMessagesCount ?: 0) + 1)
                }
            }
        }
    }

    private sealed interface PendingReadSync {
        data class Read(val conversationIds: List<Long>) : PendingReadSync

        data class NewMessage(val conversationId: Long) : PendingReadSync
    }

    fun onUpdateQuery(newQuery: String) {
        _query.value = newQuery
    }

    fun onUpdateFilter(newFilter: ConversationOverviewUtils.ConversationFilter) {
        _currentFilter.value = newFilter
    }

    fun markConversationAsHidden(conversationId: Long, hidden: Boolean): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            // Get current conversation state to check if it's favorite
            val currentConversations = updatedConversations.value.orNull() ?: emptyList()
            val conversation = currentConversations.find { it.id == conversationId }
            
            // If we're hiding a favorite conversation, also unfavorite it
            val shouldUnfavorite = hidden && conversation?.isFavorite == true
            
            val hideResult = conversationService.markConversationAsHidden(
                courseId,
                conversationId,
                hidden,
                accountService.authToken.first(),
                serverConfigurationService.serverUrl.first()
            )
                .onSuccess { isSuccessful ->
                    if (isSuccessful) {
                        requestReload.tryEmit(Unit)
                    }
                }
                .or(false)
            
            // If hiding was successful and we need to unfavorite, do that too
            if (hideResult && shouldUnfavorite) {
                conversationService.markConversationAsFavorite(
                    courseId = courseId,
                    conversationId = conversationId,
                    favorite = false,
                    authToken = accountService.authToken.first(),
                    serverUrl = serverConfigurationService.serverUrl.first()
                )
                    .onSuccess { successful ->
                        if (successful) {
                            requestReload.tryEmit(Unit)
                        }
                    }
                    .or(false)
            } else {
                hideResult
            }
        }
    }

    fun markConversationAsMuted(conversationId: Long, muted: Boolean): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            conversationService.markConversationMuted(
                courseId,
                conversationId,
                muted,
                accountService.authToken.first(),
                serverConfigurationService.serverUrl.first()
            )
                .onSuccess { isSuccessful ->
                    if (isSuccessful) {
                        requestReload.tryEmit(Unit)
                    }
                }
                .or(false)
        }
    }

    fun markConversationAsFavorite(conversationId: Long, favorite: Boolean): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            // Get current conversation state to check if it's hidden
            val currentConversations = updatedConversations.value.orNull() ?: emptyList()
            val conversation = currentConversations.find { it.id == conversationId }
            
            // If we're favoriting a hidden conversation, also unhide it
            val shouldUnhide = favorite && conversation?.isHidden == true
            
            val favoriteResult = conversationService.markConversationAsFavorite(
                courseId = courseId,
                conversationId = conversationId,
                favorite = favorite,
                authToken = accountService.authToken.first(),
                serverUrl = serverConfigurationService.serverUrl.first()
            )
                .onSuccess { successful ->
                    if (successful) {
                        requestReload.tryEmit(Unit)
                    }
                }
                .or(false)
            
            // If favoriting was successful and we need to unhide, do that too
            if (favoriteResult && shouldUnhide) {
                conversationService.markConversationAsHidden(
                    courseId,
                    conversationId,
                    hidden = false,
                    accountService.authToken.first(),
                    serverConfigurationService.serverUrl.first()
                )
                    .onSuccess { isSuccessful ->
                        if (isSuccessful) {
                            requestReload.tryEmit(Unit)
                        }
                    }
                    .or(false)
            } else {
                favoriteResult
            }
        }
    }

    fun markAllConversationsAsRead(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            conversationService.markAllConversationsAsRead(
                courseId = courseId,
                authToken = accountService.authToken.first(),
                serverUrl = serverConfigurationService.serverUrl.first()
            )
                .onSuccess { isSuccessful ->
                    if (isSuccessful) {
                        requestReload.tryEmit(Unit)
                    }
                }
                .onFailure {
                    _isDisplayingErrorDialog.value = true
                }
                .or(false)
        }
    }

    fun dismissErrorDialog() {
        _isDisplayingErrorDialog.value = false
    }

    /**
     * Marks the newest message of someone else in the conversation as unread, because the server marks messages and
     * never a conversation as unread, and rejects the messages of the user. Reloads the conversations afterwards like
     * muting and archiving do, so that the unread counts are the server's. Does nothing while another call runs, so
     * that a double tap sends one request.
     *
     * The conversation is marked as read first: the server can only mark a message as unread for a member, and marking a
     * course-wide channel as read makes the user a member of it.
     */
    fun markConversationAsUnread(conversationId: Long): Deferred<Boolean> {
        if (!isMarkingAsUnread.compareAndSet(false, true)) {
            return CompletableDeferred(false)
        }

        return viewModelScope.async(coroutineContext) {
            try {
                performMarkConversationAsUnread(conversationId)
            } finally {
                isMarkingAsUnread.set(false)
            }
        }
    }

    private suspend fun performMarkConversationAsUnread(conversationId: Long): Boolean {
        val authToken = accountService.authToken.first()
        val serverUrl = serverConfigurationService.serverUrl.first()

        // Load the messages first, so that being offline fails at once instead of waiting for the account data.
        val messages = conversationService.getNewestMessages(
            courseId = courseId,
            conversationId = conversationId,
            count = MARK_AS_UNREAD_MESSAGE_COUNT,
            authToken = authToken,
            serverUrl = serverUrl
        )
        if (messages !is NetworkResponse.Response) {
            _markAsUnreadError.value = MarkAsUnreadError.RequestFailed
            return false
        }

        val ownId = clientId.first { it !is DataState.Loading }.orNull()
        if (ownId == null) {
            _markAsUnreadError.value = MarkAsUnreadError.RequestFailed
            return false
        }

        // A message without an author cannot be marked: the server needs the author to reject own messages.
        val messageId = messages.data
            .filter { message ->
                val authorId = message.author?.id
                authorId != null && authorId != ownId
            }
            .maxByOrNull { message -> message.creationDate }
            ?.id
        if (messageId == null) {
            _markAsUnreadError.value = MarkAsUnreadError.NoMessageOfOthers
            return false
        }

        // If this fails, the next request decides whether the message is unread.
        conversationService.markConversationAsRead(
            courseId = courseId,
            conversationId = conversationId,
            authToken = authToken,
            serverUrl = serverUrl
        )

        val isSuccessful = conversationService.markMessageAsUnread(
            courseId = courseId,
            conversationId = conversationId,
            messageId = messageId,
            authToken = authToken,
            serverUrl = serverUrl
        )
            .or(false)

        if (isSuccessful) {
            requestReload.tryEmit(Unit)
        } else {
            _markAsUnreadError.value = MarkAsUnreadError.RequestFailed
        }
        return isSuccessful
    }

    fun dismissMarkAsUnreadError() {
        _markAsUnreadError.value = null
    }

    fun setConversationMessagesRead(conversationId: Long) {
        viewModelScope.launch(coroutineContext) {
            manualConversationUpdates.emit(MarkMessagesRead(conversationId))
        }
    }

    fun toggleSectionExpanded(section: ConversationsOverviewSection) {
        viewModelScope.launch(coroutineContext) {
            val currentPreferences = currentPreferences.first()

            conversationPreferenceService.updatePreferences(
                serverUrl = serverConfigurationService.serverUrl.first(),
                courseId = courseId,
                preferences = currentPreferences.toggle(section)
            )
        }
    }

    fun saveScrollPosition(position: Int) {
        _scrollPosition.value = position
    }
}

/**
 * Why a conversation could not be marked as unread.
 */
enum class MarkAsUnreadError {
    /**
     * The newest messages of the conversation are all the user's own, and the server marks only messages of others.
     */
    NoMessageOfOthers,

    /**
     * Loading the messages or the account, or marking the message, failed.
     */
    RequestFailed
}

/**
 * Emits each time the websocket connects again after a session was lost.
 * The first connect does not count, as the conversations are loaded anyway.
 */
private fun Flow<WebsocketProvider.WebsocketConnectionState>.reconnects(): Flow<Unit> = flow {
    var sessionLost = false
    collect { state ->
        if (state.isConnected) {
            if (sessionLost) emit(Unit)
            sessionLost = false
        } else if (state is WebsocketProvider.WebsocketConnectionState.WithSession) {
            sessionLost = true
        }
    }
}

private enum class LoadMode {
    EXPLICIT,
    SILENT
}

/**
 * One state of one load of the conversations. The request id makes every load a distinct value,
 * even when the server returns the same conversations again.
 */
private data class ConversationsLoad(
    val requestId: Long,
    val mode: LoadMode,
    val state: DataState<List<Conversation>>
)
