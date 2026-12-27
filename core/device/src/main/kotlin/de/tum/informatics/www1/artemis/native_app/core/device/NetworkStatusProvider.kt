package de.tum.informatics.www1.artemis.native_app.core.device

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Service that provides the current connectivity status of this device.
 */
interface NetworkStatusProvider {

    /**
     * Emits every time when the connectivity of this device to the internet changes.
     */
    val currentNetworkStatus: Flow<NetworkStatus>

    sealed class NetworkStatus {
        object Internet : NetworkStatus()
        object Unavailable : NetworkStatus()
    }
}

// Extensions
/**
 * Emits each time internet becomes available after it was unavailable.
 * The status at the start of the collection (e.g. a replayed value) never counts as a transition.
 */
fun NetworkStatusProvider.internetRegained(): Flow<Unit> = flow {
    var previous: NetworkStatusProvider.NetworkStatus? = null
    currentNetworkStatus.collect { current ->
        if (previous is NetworkStatusProvider.NetworkStatus.Unavailable &&
            current is NetworkStatusProvider.NetworkStatus.Internet
        ) {
            emit(Unit)
        }
        previous = current
    }
}
