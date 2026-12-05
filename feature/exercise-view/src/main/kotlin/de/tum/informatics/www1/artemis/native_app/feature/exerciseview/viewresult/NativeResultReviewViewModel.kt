package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Loads the protected content of one assessed result for one captured session. The loaded state survives rotation, but
 * it is never saved: neither credentials nor protected work enter a saved-state bundle.
 */
internal class NativeResultReviewViewModel(private val service: ResultReviewService) : ViewModel() {
    private data class Request(val session: ArtemisContext.LoggedIn, val exercise: Exercise, val target: ReviewTarget) {
        // The exercise snapshot is not part of the identity: a different result or session is a different review.
        val key = Triple(session, target.participationId to target.submissionId, target.result.id)
    }

    private val _state = MutableStateFlow<ReviewLoad>(ReviewLoad.Loading)
    val state: StateFlow<ReviewLoad> = _state

    private var request: Request? = null
    private var job: Job? = null

    /** Starts loading unless this exact review is already loaded or loading. */
    fun load(session: ArtemisContext.LoggedIn, exercise: Exercise, target: ReviewTarget) {
        val next = Request(session, exercise, target)
        if (next.key == request?.key) return
        start(next)
    }

    fun retry() {
        request?.let(::start)
    }

    /** The server rejected the captured session (401) while reading protected content. */
    fun onDenied() {
        _state.value = ReviewLoad.Failed(true)
    }

    private fun start(next: Request) {
        job?.cancel()
        request = next
        _state.value = ReviewLoad.Loading
        job = viewModelScope.launch {
            _state.value = try {
                ReviewLoad.Ready(service.load(next.session, next.exercise, next.target))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ReviewLoad.Failed(isReviewAccessDenied(error))
            }
        }
    }

    override fun onCleared() {
        _state.value = ReviewLoad.Loading
        request = null
    }
}
