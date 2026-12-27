package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.performAutoReloadingNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.ReloadableViewModel
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.ProblemStatementService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.runningReduce
import kotlinx.coroutines.flow.stateIn

internal class ProblemStatementViewModel(
    problemStatementService: ProblemStatementService,
    networkStatusProvider: NetworkStatusProvider
) : ReloadableViewModel() {

    private val problemStatement = MutableStateFlow<ProblemStatement?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val html: StateFlow<DataState<String>> = problemStatement
        .filterNotNull()
        .flatMapLatest { problemStatement ->
            problemStatementService.performAutoReloadingNetworkCall(networkStatusProvider, requestReload) {
                render(problemStatement)
            }
        }
        // Keeps the text in place while it is rendered again, for example with a new test result.
        .runningReduce { old, new -> if (new is DataState.Loading && old is DataState.Success) old else new }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DataState.Loading())

    fun show(problemStatement: ProblemStatement) {
        this.problemStatement.value = problemStatement
    }
}
