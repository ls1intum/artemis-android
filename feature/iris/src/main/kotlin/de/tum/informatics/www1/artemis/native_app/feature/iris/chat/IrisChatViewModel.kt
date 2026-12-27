package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisUserSession
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.IrisCitation
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisCitationSource
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessageRequest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisFailure
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisService
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.irisFailure
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

data class IrisChatState(
    val conversation: IrisConversation,
    /** Why the messages could not be loaded, null after a successful load. */
    val loadFailure: IrisFailure? = null,
    val delivery: Delivery = Delivery.Idle,
    /** What the next question is about, null if that does not change. */
    val nextContext: IrisContext? = null,
    val notice: IrisChatNotice? = null,
    /** A new chat is being created or this one is being deleted. */
    val isLeaving: Boolean = false
) {
    enum class Delivery {
        Idle,
        Sending,

        /** No answer confirmed that the server received the draft. It may already be part of the chat. */
        Unconfirmed
    }

    /** The lecture or exercise the next question is about, null for the whole course. */
    val displayedContext: IrisContext?
        get() = (nextContext ?: conversation.context)?.takeIf { it.isSpecific }

    val canSend: Boolean
        get() = conversation.isLoaded && delivery != Delivery.Sending && conversation.run !is IrisRun.Waiting
}

enum class IrisChatNotice {
    NotSent,
    RateLimited,
    Forbidden,
    NotRated,
    NotDeleted,
    NoNewChat
}

sealed interface IrisChatEvent {
    data class OpenChat(val sessionId: Long, val draft: String?) : IrisChatEvent
    data object Deleted : IrisChatEvent
}

internal class IrisChatViewModel(
    courseId: Long,
    private val sessionId: Long,
    initialContext: IrisContext?,
    private val irisService: IrisService,
    private val savedStateHandle: SavedStateHandle,
    awaitUserSession: suspend () -> IrisUserSession?,
    private val now: () -> Instant = Clock.System::now,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val scope = viewModelScope + coroutineContext

    private val _state = MutableStateFlow(IrisChatState(IrisConversation(courseId)))
    val state: StateFlow<IrisChatState> = _state.asStateFlow()

    private val _events = Channel<IrisChatEvent>(Channel.UNLIMITED)
    val events: Flow<IrisChatEvent> = _events.receiveAsFlow()

    var draft: String by mutableStateOf("")
        private set

    private val userSession = scope.async {
        awaitUserSession()?.also { restoreDraft(it, initialContext) }
    }

    /** Loads one after the other, so an older answer never replaces a newer one. */
    private val historyMutex = Mutex()

    /** The question whose arrival at the server is not confirmed yet. */
    private var undeliveredQuestion: IrisMessageRequest? = null

    /** What [undeliveredQuestion] is about, null if it does not change that. */
    private var undeliveredContext: IrisContext? = null

    private var lastSignOfLife: Instant = Instant.DISTANT_PAST

    /**
     * Keeps the chat up to date while it is visible. The server does not repeat what was missed in the meantime, so the
     * messages are loaded at the start, after every new subscription, and regularly while an answer is expected.
     */
    suspend fun observe() {
        if (userSession.await() == null) return
        coroutineScope {
            launch { loadHistory() }
            launch {
                irisService.observe(sessionId).collect { data ->
                    when (data) {
                        is WebsocketProvider.WebsocketData.Subscribe -> launch { loadHistory() }
                        is WebsocketProvider.WebsocketData.Message -> onFrame(data.message)
                        is WebsocketProvider.WebsocketData.Disconnect -> Unit
                    }
                }
            }
            launch {
                _state.map { it.conversation.run is IrisRun.Waiting }.distinctUntilChanged().collectLatest { isWaiting ->
                    if (isWaiting) awaitAnswer()
                }
            }
        }
    }

    private suspend fun awaitAnswer() {
        lastSignOfLife = now()
        while (true) {
            delay(RELOAD_INTERVAL)
            loadHistory()
            if (now() - lastSignOfLife >= IrisConversation.ANSWER_TIMEOUT) {
                updateConversation { it.afterNoSignOfLife() }
            }
        }
    }

    fun reload() {
        scope.launch { loadHistory() }
    }

    private suspend fun loadHistory() = historyMutex.withLock {
        val revision = _state.value.conversation.revision
        val response = irisService.getSession(_state.value.conversation.courseId, sessionId)
        ifCurrent {
            when (response) {
                is NetworkResponse.Response -> {
                    val knownMessages = _state.value.conversation.messages.size
                    updateConversation { it.afterHistory(response.data, revision, now()) }
                    if (_state.value.nextContext?.isSameAs(_state.value.conversation.context) == true) updateNextContext(null)
                    if (_state.value.conversation.messages.size > knownMessages) lastSignOfLife = now()
                    _state.update { it.copy(loadFailure = null) }
                }

                is NetworkResponse.Failure -> _state.update { it.copy(loadFailure = response.irisFailure) }
            }
        }
    }

    private suspend fun onFrame(frame: IrisFrame) = ifCurrent {
        lastSignOfLife = now()
        updateConversation { it.afterFrame(frame) }
        // The own question comes back over the websocket, sometimes earlier than the response to it.
        frame.message
            ?.takeIf { it.sender == IrisSender.User && it.messageDifferentiator != null }
            ?.takeIf { it.messageDifferentiator == undeliveredQuestion?.messageDifferentiator }
            ?.let(::onDelivered)
    }

    fun updateDraft(text: String) {
        draft = text
        savedStateHandle[KEY_DRAFT] = text
        if (text.isBlank() && _state.value.delivery == IrisChatState.Delivery.Unconfirmed) {
            // There is nothing left that could be sent twice.
            savedStateHandle[KEY_IS_DRAFT_SENT] = false
            _state.update { it.copy(delivery = IrisChatState.Delivery.Idle) }
        }
    }

    /**
     * Adds a question from another chat to what the user has already written here.
     */
    fun offerDraft(text: String) {
        scope.launch {
            if (userSession.await() != null) addToDraft(text)
        }
    }

    private fun addToDraft(text: String) =
        updateDraft(listOf(draft, text).filter { it.isNotBlank() }.joinToString("\n"))

    /**
     * @param context what the next question is about, null for the whole course.
     */
    fun selectContext(context: IrisContext?) {
        val selected = context ?: IrisContext(IrisChatMode.Course, _state.value.conversation.courseId)
        updateNextContext(selected.takeUnless { it.isSameAs(_state.value.conversation.context) })
    }

    private fun updateNextContext(context: IrisContext?) {
        savedStateHandle[KEY_NEXT_CONTEXT] = context?.let(Json::encodeToString)
        _state.update { it.copy(nextContext = context) }
    }

    /**
     * Where the source can be found now. Its page is only used if the slides did not change since the answer.
     */
    suspend fun destination(citation: IrisCitation, source: IrisCitationSource): IrisDestination {
        val currentVersion = if (citation.page != null && citation.attachmentVersion != null) {
            irisService.getAttachmentVersion(source.entityId).orNull()
        } else {
            null
        }
        return citation.destination(source, currentVersion)
    }

    /**
     * Also sends a draft again whose arrival is unconfirmed, so the question can end up in the chat twice.
     */
    fun send() {
        val text = draft.trim()
        if (text.isEmpty() || !_state.value.canSend) return

        val context = _state.value.nextContext
        val question = IrisMessageRequest(text, messageDifferentiator = Random.nextInt(1, Int.MAX_VALUE), context)
        val before = _state.value.conversation
        undeliveredQuestion = question
        undeliveredContext = context
        // Remembered, because the app can be closed before an answer arrives.
        savedStateHandle[KEY_IS_DRAFT_SENT] = true
        _state.update {
            it.copy(
                conversation = it.conversation.afterAsking(),
                delivery = IrisChatState.Delivery.Sending,
                notice = null
            )
        }
        scope.launch {
            // Whoever leaves the chat now still wants an answer.
            val response = withContext(NonCancellable) { irisService.sendMessage(sessionId, question) }
            ifCurrent {
                when (response) {
                    is NetworkResponse.Response -> {
                        lastSignOfLife = now()
                        if (undeliveredQuestion === question) {
                            onDelivered(response.data)
                        } else {
                            updateConversation { it.withMessage(response.data) }
                        }
                    }

                    // The question may have come back over the websocket although its answer got lost.
                    is NetworkResponse.Failure ->
                        if (undeliveredQuestion === question) onNotDelivered(response.irisFailure, before)
                }
            }
        }
    }

    private fun onDelivered(message: IrisMessage) {
        val sentText = undeliveredQuestion?.content?.singleOrNull()?.textContent
        val context = undeliveredContext
        undeliveredQuestion = null
        undeliveredContext = null
        savedStateHandle[KEY_IS_DRAFT_SENT] = false
        // An unconfirmed question can arrive after the user has written something else.
        if (draft.trim() == sentText) updateDraft("")
        _state.update {
            val conversation = it.conversation
            val asked = if (conversation.run is IrisRun.Waiting) conversation else conversation.afterAsking()
            it.copy(
                conversation = asked.afterSent(message, context),
                delivery = IrisChatState.Delivery.Idle
            )
        }
        if (context != null && _state.value.nextContext == context) updateNextContext(null)
    }

    private suspend fun onNotDelivered(failure: IrisFailure, before: IrisConversation) {
        if (failure == IrisFailure.Unconfirmed) {
            updateConversation { it.afterNotAsked(null) }
            // The question keeps its number: it still counts as delivered if it comes back later.
            _state.update { it.copy(delivery = IrisChatState.Delivery.Unconfirmed) }
            loadHistory()
        } else {
            updateConversation { it.afterNotAsked(before) }
            undeliveredQuestion = null
            savedStateHandle[KEY_IS_DRAFT_SENT] = false
            _state.update {
                it.copy(delivery = IrisChatState.Delivery.Idle, notice = failure.toNotice(IrisChatNotice.NotSent))
            }
        }
    }

    /**
     * Asks Iris the last question again after its run failed. If the server does not accept that any more, because Iris
     * had already begun to answer, the question is put into the draft.
     */
    fun retry() {
        val messageId = _state.value.conversation.resendableMessageId
        if (messageId == null) {
            lastQuestion()?.let(::addToDraft)
            return
        }
        _state.update { it.copy(conversation = it.conversation.afterAskingAgain(messageId), notice = null) }
        scope.launch {
            val response = irisService.resendMessage(sessionId, messageId)
            if (response is NetworkResponse.Failure) ifCurrent {
                if (response.irisFailure == IrisFailure.Unconfirmed) {
                    updateConversation { it.afterNoSignOfLife() }
                } else {
                    updateConversation { it.afterRunFailed() }
                    _state.update { it.copy(notice = response.irisFailure.toNotice(IrisChatNotice.NotSent)) }
                }
            }
        }
    }

    fun openNewChat() = openNewChat(draft = null)

    fun askInNewChat() = openNewChat(draft = lastQuestion())

    private fun openNewChat(draft: String?) = leave(IrisChatNotice.NoNewChat) {
        irisService.createSession(_state.value.conversation.courseId).bind { IrisChatEvent.OpenChat(it.id, draft) }
    }

    fun delete() = leave(IrisChatNotice.NotDeleted) {
        irisService.deleteSession(sessionId).bind { IrisChatEvent.Deleted }
    }

    private fun leave(notice: IrisChatNotice, request: suspend () -> NetworkResponse<IrisChatEvent>) {
        if (_state.value.isLeaving) return
        _state.update { it.copy(isLeaving = true, notice = null) }
        scope.launch {
            val response = request()
            ifCurrent {
                _state.update { it.copy(isLeaving = false) }
                when (response) {
                    is NetworkResponse.Response -> _events.send(response.data)
                    is NetworkResponse.Failure -> _state.update { it.copy(notice = response.irisFailure.toNotice(notice)) }
                }
            }
        }
    }

    fun rate(messageId: Long, isHelpful: Boolean) {
        scope.launch {
            val response = irisService.rateMessage(sessionId, messageId, isHelpful)
            ifCurrent {
                when (response) {
                    is NetworkResponse.Response -> updateConversation { it.withMessage(response.data) }
                    is NetworkResponse.Failure -> _state.update {
                        it.copy(notice = response.irisFailure.toNotice(IrisChatNotice.NotRated))
                    }
                }
            }
        }
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }

    private fun lastQuestion(): String? =
        _state.value.conversation.messages.lastOrNull { it.sender == IrisSender.User }?.text

    private fun updateConversation(change: (IrisConversation) -> IrisConversation) =
        _state.update { it.copy(conversation = change(it.conversation)) }

    /**
     * Drops what arrives after the user has signed out or changed.
     */
    private suspend inline fun ifCurrent(action: () -> Unit) {
        if (userSession.await()?.isCurrent?.invoke() == true) action()
    }

    private fun restoreDraft(session: IrisUserSession, initialContext: IrisContext?) {
        val isOwn = savedStateHandle.get<String>(KEY_OWNER) == session.owner
        val saved = savedStateHandle.get<String>(KEY_DRAFT).takeIf { isOwn }
        if (isOwn && savedStateHandle.get<Boolean>(KEY_IS_DRAFT_SENT) == true) {
            _state.update { it.copy(delivery = IrisChatState.Delivery.Unconfirmed) }
        }
        updateNextContext(
            if (isOwn) {
                savedStateHandle.get<String>(KEY_NEXT_CONTEXT)?.let { Json.decodeFromString<IrisContext>(it) }
            } else {
                initialContext
            }
        )
        savedStateHandle[KEY_OWNER] = session.owner
        if (!isOwn) savedStateHandle[KEY_IS_DRAFT_SENT] = false
        updateDraft(saved.orEmpty())
    }

    private fun IrisFailure.toNotice(other: IrisChatNotice): IrisChatNotice = when (this) {
        IrisFailure.Forbidden -> IrisChatNotice.Forbidden
        IrisFailure.RateLimited -> IrisChatNotice.RateLimited
        IrisFailure.Rejected,
        IrisFailure.Unconfirmed -> other
    }

    private companion object {
        private const val KEY_OWNER = "owner"
        private const val KEY_DRAFT = "draft"
        private const val KEY_IS_DRAFT_SENT = "isDraftSent"
        private const val KEY_NEXT_CONTEXT = "nextContext"

        private val RELOAD_INTERVAL = 10.seconds
    }
}
