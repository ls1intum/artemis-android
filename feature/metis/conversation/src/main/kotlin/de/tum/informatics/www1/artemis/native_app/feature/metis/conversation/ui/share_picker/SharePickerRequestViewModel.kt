package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.LoginSession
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
 * logout, another login, another server or a clear of the queue leave the picker, even after the assignment. The
 * identity of the assignment is read from the services, never from the link of the picker.
 *
 * @param requestId the id from the link of the picker, which any app can launch: an unknown id changes nothing.
 */
class SharePickerRequestViewModel(
    private val requestId: String,
    private val pendingConversationShares: PendingConversationShares,
    private val accountService: AccountService,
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
        val identity: PendingConversationShares.Identity?,
        val generation: Long,
        val request: PendingConversationShares.PendingRequest?
    )

    /**
     * The login and the generation that the request was checked against when the picker opened.
     */
    private data class Baseline(
        val identity: PendingConversationShares.Identity,
        val generation: Long
    )

    private val _state = MutableStateFlow<State>(State.Opening)
    val state: StateFlow<State> = _state.asStateFlow()

    private val snapshots = combine(
        accountService.authenticationData,
        serverConfigurationService.serverUrl,
        pendingConversationShares.state
    ) { authentication, serverUrl, queue ->
        val identity = (authentication as? AccountService.AuthenticationData.LoggedIn)?.let {
            PendingConversationShares.Identity(serverUrl, it.username, LoginSession.of(it.authToken))
        }
        Snapshot(identity, queue.generation, queue.requests.firstOrNull { it.id == requestId })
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
                PendingConversationShares.Identity(entry.serverUrl, entry.username, entry.session) == snapshot.identity
            if (!isCurrent || snapshot.identity == null) {
                _state.value = State.Left
                return
            }
            baseline = Baseline(snapshot.identity, snapshot.generation)
            _state.compareAndSet(State.Opening, State.Picking())
            return
        }

        if (snapshot.identity != current.identity || snapshot.generation != current.generation) {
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
            val identity = currentIdentity()
            val host = serverConfigurationService.host.first()
            if (_state.value != State.Assigning) return@launch
            if (identity == null) {
                _state.value = State.Left
                return@launch
            }

            val key = PendingConversationShares.Key(host, courseId, conversationId)
            val result = pendingConversationShares.assign(requestId, key, identity)
            when (result) {
                PendingConversationShares.AssignResult.ASSIGNED ->
                    _state.compareAndSet(State.Assigning, State.Assigned(courseId, conversationId))

                PendingConversationShares.AssignResult.FULL ->
                    _state.compareAndSet(State.Assigning, State.Picking(full = State.FullConversation(courseId, conversationId)))

                PendingConversationShares.AssignResult.STALE -> {
                    val isSameLogin = baseline?.identity == identity &&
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

    private suspend fun currentIdentity(): PendingConversationShares.Identity? {
        val signedIn = accountService.authenticationData.first() as? AccountService.AuthenticationData.LoggedIn
            ?: return null
        val serverUrl = serverConfigurationService.serverUrl.first()
        return PendingConversationShares.Identity(serverUrl, signedIn.username, LoginSession.of(signedIn.authToken))
    }
}
