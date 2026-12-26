package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.ai_experience

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Instant

data class AiExperienceState(
    val selection: AiSelectionDecision? = null,
    val lastChanged: Instant? = null,
    val activity: Activity = Activity.Loading,
    val problem: Problem? = null
) {
    enum class Activity {
        Idle,
        Loading,
        Saving
    }

    enum class Problem {
        /** The current decision could not be loaded. */
        LoadFailed,

        /** The server refused the change. */
        NotSaved,

        /** It is unknown whether the change was saved. [selection] is what the server reports. */
        Unconfirmed,

        /** It is unknown whether the change was saved, and the server cannot be reached. */
        Unknown
    }
}

internal class AiExperienceViewModel(
    private val accountDataService: AccountDataService,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val scope = viewModelScope + coroutineContext

    private val _state = MutableStateFlow(AiExperienceState())
    val state: StateFlow<AiExperienceState> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        loadJob = scope.launch {
            accountDataService.getCachedAccountData()?.let { cached -> _state.update { it.showing(cached) } }
            loadFromServer()
        }
    }

    fun reload() {
        if (_state.value.activity != AiExperienceState.Activity.Idle) return
        _state.update { it.copy(activity = AiExperienceState.Activity.Loading, problem = null) }
        loadJob = scope.launch { loadFromServer() }
    }

    fun select(selection: AiSelectionDecision) {
        val current = _state.value
        if (current.activity == AiExperienceState.Activity.Saving) return
        // While loading, the shown decision comes from the cache and may be outdated.
        val isConfirmed = current.activity == AiExperienceState.Activity.Idle && current.problem == null
        if (current.selection == selection && isConfirmed) return

        // A response that was requested before this decision must not replace it.
        loadJob?.cancel()
        _state.update { it.copy(activity = AiExperienceState.Activity.Saving, problem = null) }
        scope.launch {
            val result = accountDataService.updateAiSelection(selection)
            _state.update { it.after(result).copy(activity = AiExperienceState.Activity.Idle) }
        }
    }

    private suspend fun loadFromServer() {
        val response = accountDataService.getAccountData()
        // A change that was still running when the cache was read may have changed it.
        val account = response.orNull() ?: accountDataService.getCachedAccountData()
        _state.update {
            val current = it.showing(account)
            when (response) {
                is NetworkResponse.Response -> current
                is NetworkResponse.Failure -> current.copy(problem = AiExperienceState.Problem.LoadFailed)
            }.copy(activity = AiExperienceState.Activity.Idle)
        }
    }

    private fun AiExperienceState.showing(account: Account?) = copy(
        selection = account?.selectedLLMUsage,
        lastChanged = account?.selectedLLMUsageTimestamp
    )

    private fun AiExperienceState.after(result: AiSelectionUpdateResult) = when (result) {
        is AiSelectionUpdateResult.Saved -> copy(selection = result.selection, lastChanged = result.timestamp)

        AiSelectionUpdateResult.Rejected -> copy(problem = AiExperienceState.Problem.NotSaved)

        is AiSelectionUpdateResult.Unconfirmed -> copy(
            selection = result.serverState?.selection,
            lastChanged = result.serverState?.timestamp,
            problem = if (result.serverState == null) {
                AiExperienceState.Problem.Unknown
            } else {
                AiExperienceState.Problem.Unconfirmed
            }
        )

        AiSelectionUpdateResult.SessionEnded -> this
    }
}
