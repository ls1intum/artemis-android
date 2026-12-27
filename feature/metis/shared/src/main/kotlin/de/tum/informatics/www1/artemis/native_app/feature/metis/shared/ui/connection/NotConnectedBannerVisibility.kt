package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.connection

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * How long the websocket has to stay disconnected before the "not connected" banner is shown.
 */
val NotConnectedBannerGracePeriod: Duration = 2.seconds

/**
 * Maps the websocket connectivity to the visibility of the "not connected" banner.
 * The banner only becomes visible once the connection has been down for [gracePeriod] without a break,
 * also when it is disconnected from the start. Repeated disconnected values do not postpone it,
 * and a connect hides it at once.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun Flow<Boolean>.notConnectedBannerVisible(
    gracePeriod: Duration = NotConnectedBannerGracePeriod
): Flow<Boolean> = distinctUntilChanged()
    .transformLatest { isConnected ->
        emit(false)
        if (!isConnected) {
            delay(gracePeriod)
            emit(true)
        }
    }
    .distinctUntilChanged()
