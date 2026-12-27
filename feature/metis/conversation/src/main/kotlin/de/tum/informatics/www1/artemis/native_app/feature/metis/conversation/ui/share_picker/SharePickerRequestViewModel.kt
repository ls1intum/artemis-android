package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The picker of the course and the conversation of one share to the app itself, see
 * [PendingConversationShares.addRequest]. Shared by both steps of the picker, so that both know the outcome.
 *
 * The picker only picks for the login that is signed in when it opens and for the request as long as it waits. A
 * logout, another login, another server or a clear of the queue leave the picker, even after the assignment. Renewing
 * the login keeps it. The session of the assignment is read from the gate, never from the link of the picker.
 *
 * @param requestId the id from the link of the picker, which any app can launch: an unknown id changes nothing.
 */
class SharePickerRequestViewModel(
    private val requestId: String,
    private val pendingConversationShares: PendingConversationShares,
    private val sessionGate: SessionGate,
    private val serverConfigurationService: ServerConfigurationService,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    sealed interface State {
        /**
         * The request is not checked yet.
         */
        data object Opening : State

        /**
         * @param full the conversation that refused the share, as it holds the most shares already.
         */
        data class Picking(val full: FullConversation? = null) : State {

            /**
             * The conversation of [courseId] that refused the share, ids repeat across courses.
             */
            fun fullConversationIdIn(courseId: Long): Long? = full?.takeIf { it.courseId == courseId }?.conversationId
        }

        data class FullConversation(val courseId: Long, val conversationId: Long)

        data object Assigning : State

        /**
         * The share waits for the conversation, which the picker opens now, see [onNavigated].
         */
        data class Assigned(val courseId: Long, val conversationId: Long) : State

        data object Navigated : State

        /**
         * A newer share took the place of the request.
         */
        data object Expired : State

        /**
         * The request is unknown, closed or of a login that is no longer signed in.
         */
        data object Left : State
    }

    private data class Snapshot(
        val token: SessionToken?,
        val generation: Long,
        val request: PendingConversationShares.PendingRequest?
    )

    /**
     * The login and the generation that the request was checked against when the picker opened.
     */
    private data class Baseline(
        val token: SessionToken,
        val generation: Long
    )

    private val _state = MutableStateFlow<State>(State.Opening)
    val state: StateFlow<State> = _state.asStateFlow()

    private val snapshots = combine(
        sessionGate.sessions,
        pendingConversationShares.state
    ) { session, queue ->
        Snapshot(session?.token, queue.generation, queue.requests.firstOrNull { it.id == requestId })
    }

    private var baseline: Baseline? = null

    init {
        viewModelScope.launch(coroutineContext) {
            snapshots.collect(::onSnapshot)
        }
    }

    private fun onSnapshot(snapshot: Snapshot) {
        val current = baseline
        if (current == null) {
            val entry = snapshot.request?.entry
            val isCurrent = entry != null &&
                entry.generation == snapshot.generation &&
                entry.token == snapshot.token
            if (!isCurrent || snapshot.token == null) {
                _state.value = State.Left
                return
            }
            baseline = Baseline(snapshot.token, snapshot.generation)
            _state.compareAndSet(State.Opening, State.Picking())
            return
        }

        if (snapshot.token != current.token || snapshot.generation != current.generation) {
            // Overrides an assignment as well, the share of that login is dropped from the queue anyway.
            _state.value = State.Left
            return
        }
        // While an assignment runs or after it, the request is gone because of it.
        if (snapshot.request == null) {
            _state.update { state -> if (state is State.Picking) State.Expired else state }
        }
    }

    /**
     * Moves the share to the conversation, unless the picker left or expired in the meantime.
     */
    fun assign(courseId: Long, conversationId: Long) {
        val current = _state.value
        if (current !is State.Picking || !_state.compareAndSet(current, State.Assigning)) return

        viewModelScope.launch(coroutineContext) {
            val host = serverConfigurationService.host.first()
            val token = sessionGate.currentSnapshot()?.token
            if (_state.value != State.Assigning) return@launch
            if (token == null) {
                _state.value = State.Left
                return@launch
            }

            val key = PendingConversationShares.Key(host, courseId, conversationId)
            val result = pendingConversationShares.assign(requestId, key, token)
            when (result) {
                PendingConversationShares.AssignResult.ASSIGNED ->
                    _state.compareAndSet(State.Assigning, State.Assigned(courseId, conversationId))

                PendingConversationShares.AssignResult.FULL ->
                    _state.compareAndSet(State.Assigning, State.Picking(full = State.FullConversation(courseId, conversationId)))

                PendingConversationShares.AssignResult.STALE -> {
                    val isSameLogin = baseline?.token == token &&
                        baseline?.generation == pendingConversationShares.state.value.generation
                    _state.compareAndSet(State.Assigning, if (isSameLogin) State.Expired else State.Left)
                }
            }
        }
    }

    /**
     * Closes the picker and drops its request, e.g. on Back on the course step.
     */
    fun discard() {
        _state.update { state -> if (state is State.Assigned || state == State.Navigated) state else State.Left }
        if (_state.value == State.Left) pendingConversationShares.discard(requestId)
    }

    /**
     * Called once the picker opened the conversation of [State.Assigned], so that it is not opened again.
     */
    fun onNavigated() {
        _state.update { state -> if (state is State.Assigned) State.Navigated else state }
    }
}
