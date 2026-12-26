package de.tum.informatics.www1.artemis.native_app.feature.iris.ask

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisService
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus

internal data class AskIrisState(
    /** Whether the course has Iris. */
    val isAvailable: Boolean = false,
    val isOpening: Boolean = false,
    val hasFailed: Boolean = false
)

internal sealed interface AskIrisEvent {
    data object OpenIrisTab : AskIrisEvent

    data class OpenChat(val sessionId: Long) : AskIrisEvent
}

/**
 * Finds the chat about a lecture or an exercise.
 */
internal class AskIrisViewModel(
    private val courseId: Long,
    private val context: IrisContext,
    private val courseService: CourseService,
    private val accountDataService: AccountDataService,
    private val irisService: IrisService,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val scope = viewModelScope + coroutineContext

    private val _state = MutableStateFlow(AskIrisState())
    val state: StateFlow<AskIrisState> = _state.asStateFlow()

    private val _events = Channel<AskIrisEvent>(Channel.UNLIMITED)
    val events: Flow<AskIrisEvent> = _events.receiveAsFlow()

    init {
        scope.launch {
            val isAvailable = courseService.getAvailableTabs(courseId).orNull()?.iris == true
            _state.update { it.copy(isAvailable = isAvailable) }
        }
    }

    fun ask() {
        if (_state.value.isOpening) return
        _state.update { it.copy(isOpening = true) }
        scope.launch {
            if (!isAiEnabled()) {
                _events.send(AskIrisEvent.OpenIrisTab)
            } else {
                when (val session = irisService.getCurrentSession(context.mode, context.entityId)) {
                    is NetworkResponse.Response -> _events.send(AskIrisEvent.OpenChat(session.data.id))
                    is NetworkResponse.Failure -> _state.update { it.copy(hasFailed = true) }
                }
            }
            _state.update { it.copy(isOpening = false) }
        }
    }

    /** The tab says so if the decision cannot be loaded. */
    private suspend fun isAiEnabled(): Boolean {
        val account = accountDataService.getCachedAccountData()?.takeIf { it.selectedLLMUsage?.isAiEnabled == true }
            ?: accountDataService.getAccountData().orNull()
        return account?.selectedLLMUsage?.isAiEnabled == true
    }

    fun dismissFailure() = _state.update { it.copy(hasFailed = false) }
}
