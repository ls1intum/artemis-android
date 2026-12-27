package de.tum.informatics.www1.artemis.native_app.feature.iris.list

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.isSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisService
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

data class IrisSessionListState(
    /** The user's decision on the use of AI. Iris needs their consent. */
    val aiSelection: DataState<AiSelectionDecision?> = DataState.Loading(),
    val sessions: DataState<List<IrisSessionSummary>> = DataState.Loading(),
    val query: String = "",
    val isRefreshing: Boolean = false,
    val isCreating: Boolean = false,
    val notice: Notice? = null
) {
    enum class Notice {
        NotRefreshed,
        NotDeleted,
        NoNewChat
    }

    val displayedSessions: List<IrisSessionSummary>
        get() = sessions.orElse(emptyList()).filter { it.title.orEmpty().contains(query.trim(), ignoreCase = true) }
}

sealed interface IrisSessionListEvent {
    data class OpenChat(val sessionId: Long) : IrisSessionListEvent
    data class Deleted(val sessionId: Long) : IrisSessionListEvent
}

internal class IrisSessionListViewModel(
    private val courseId: Long,
    private val irisService: IrisService,
    private val accountDataService: AccountDataService,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val scope = viewModelScope + coroutineContext

    private val _state = MutableStateFlow(IrisSessionListState())
    val state: StateFlow<IrisSessionListState> = _state.asStateFlow()

    private val _events = Channel<IrisSessionListEvent>(Channel.UNLIMITED)
    val events: Flow<IrisSessionListEvent> = _events.receiveAsFlow()

    private var refreshJob: Job? = null

    /**
     * Called whenever the list becomes visible: the decision on AI may have been changed in the settings, and chats get
     * their title while they are open.
     *
     * @param isRequested whether the user asked for it and expects to see that it happens
     */
    fun refresh(isRequested: Boolean = false) {
        refreshJob?.cancel()
        _state.update { it.copy(isRefreshing = isRequested) }
        refreshJob = scope.launch {
            val cached = accountDataService.getCachedAccountData()?.selectedLLMUsage
            if (cached?.isAiEnabled == true) {
                // Consent given earlier is enough to start. The server checks it with every request.
                _state.update { it.copy(aiSelection = DataState.Success(cached)) }
                launch { loadSessions() }
            }
            when (val account = accountDataService.getAccountData()) {
                is NetworkResponse.Response -> {
                    val selection = account.data.selectedLLMUsage
                    _state.update { it.copy(aiSelection = DataState.Success(selection)) }
                    if (selection?.isAiEnabled == true && cached?.isAiEnabled != true) loadSessions()
                }

                is NetworkResponse.Failure -> if (cached?.isAiEnabled != true) {
                    _state.update { it.copy(aiSelection = DataState.Failure(account.exception)) }
                }
            }
        }.also { job ->
            job.invokeOnCompletion { cause -> if (cause == null) _state.update { it.copy(isRefreshing = false) } }
        }
    }

    private suspend fun loadSessions() {
        val response = irisService.getSessions(courseId)
        _state.update { state ->
            when {
                response is NetworkResponse.Response ->
                    state.copy(sessions = DataState.Success(response.data.sortedByDescending { it.lastUsed }))

                // Keep what is already shown.
                state.sessions.isSuccess -> state.copy(notice = IrisSessionListState.Notice.NotRefreshed)
                else -> state.copy(sessions = DataState.Failure((response as NetworkResponse.Failure).exception))
            }
        }
    }

    fun updateQuery(query: String) = _state.update { it.copy(query = query) }

    fun createChat() {
        if (_state.value.isCreating) return
        _state.update { it.copy(isCreating = true, notice = null) }
        scope.launch {
            val response = irisService.createSession(courseId)
            _state.update { it.copy(isCreating = false) }
            when (response) {
                is NetworkResponse.Response -> _events.send(IrisSessionListEvent.OpenChat(response.data.id))
                is NetworkResponse.Failure ->
                    _state.update { it.copy(notice = IrisSessionListState.Notice.NoNewChat) }
            }
        }
    }

    fun delete(sessionId: Long) {
        scope.launch {
            when (irisService.deleteSession(sessionId)) {
                is NetworkResponse.Response -> {
                    _state.update { state ->
                        state.copy(sessions = state.sessions.bind { sessions -> sessions.filter { it.id != sessionId } })
                    }
                    _events.send(IrisSessionListEvent.Deleted(sessionId))
                }

                is NetworkResponse.Failure ->
                    _state.update { it.copy(notice = IrisSessionListState.Notice.NotDeleted) }
            }
        }
    }

    fun dismissNotice() = _state.update { it.copy(notice = null) }
}
