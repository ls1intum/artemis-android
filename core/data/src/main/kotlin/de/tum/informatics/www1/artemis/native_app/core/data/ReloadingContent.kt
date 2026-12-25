package de.tum.informatics.www1.artemis.native_app.core.data

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.transform

/**
 * Loads content that stays on the screen while it is loaded again, also when that fails.
 *
 * @param isIncomplete true if a loaded answer lacks parts that could not be loaded. While older content is shown, this
 * is reported like a failed reload.
 * @param keepLoadedParts fills the parts an incomplete answer lacks from the content loaded before.
 */
class ReloadingContent<T>(
    private val isIncomplete: (T) -> Boolean = { false },
    private val keepLoadedParts: (previous: T, new: T) -> T = { _, new -> new }
) {

    private val _isRefreshing = MutableStateFlow(true)

    /**
     * True while the content is loaded, also when the previously loaded one is still shown.
     */
    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    private val _refreshFailed = Channel<Unit>(Channel.CONFLATED)

    /**
     * Emits when a reload failed and the previously loaded content is still shown.
     */
    val refreshFailed: Flow<Unit> = _refreshFailed.receiveAsFlow()

    /**
     * Loads on start and whenever [reload] emits. The answer to an older request never replaces a newer one.
     * Every collection starts without content. Collect again when the user or the server changes.
     */
    fun load(reload: Flow<Unit>, request: () -> Flow<DataState<T>>): Flow<DataState<T>> = flow {
        var loaded: DataState.Success<T>? = null

        emitAll(
            reload.onStart { emit(Unit) }.flatMapLatest {
                var isFailureReported = false
                // The report waits while another screen is open, and may be outdated by then.
                _refreshFailed.tryReceive()

                request().transform { dataState ->
                    _isRefreshing.value = dataState is DataState.Loading
                    val previous = loaded

                    if (dataState is DataState.Success) {
                        val current = when (previous) {
                            null -> dataState
                            else -> DataState.Success(keepLoadedParts(previous.data, dataState.data))
                        }
                        loaded = current
                        emit(current)
                    } else if (previous == null) {
                        emit(dataState)
                    }

                    val isFailed = when (dataState) {
                        is DataState.Success -> isIncomplete(dataState.data)
                        is DataState.Failure -> true
                        is DataState.Loading -> false
                    }
                    if (previous != null && isFailed && !isFailureReported) {
                        // The request is repeated whenever the connectivity changes, but reported only once.
                        isFailureReported = true
                        _refreshFailed.trySend(Unit)
                    } else if (dataState is DataState.Success && !isFailed) {
                        _refreshFailed.tryReceive()
                    }
                }
            }
        )
    }
}
