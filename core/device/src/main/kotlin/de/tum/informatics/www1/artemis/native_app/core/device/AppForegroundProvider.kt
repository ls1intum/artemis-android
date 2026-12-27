package de.tum.informatics.www1.artemis.native_app.core.device

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Service that tells whether the app is in the foreground, i.e. whether one of its activities is started.
 */
interface AppForegroundProvider {

    /**
     * Emits the current state on collection and then every change.
     */
    val isInForeground: Flow<Boolean>
}

/**
 * Emits each time the app comes back to the foreground after it has been in the background.
 * The state at the start of the collection never counts as a return.
 */
fun AppForegroundProvider.returnsToForeground(): Flow<Unit> = flow {
    var previous: Boolean? = null
    isInForeground.collect { current ->
        if (previous == false && current) {
            emit(Unit)
        }
        previous = current
    }
}
