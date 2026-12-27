package de.tum.informatics.www1.artemis.native_app.core.common

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * @param clock the clock that decides whether the time has passed. Defaults to the clock of the device, which may be wrong.
 */
fun Instant.hasPassedFlow(clock: Clock = Clock.System): Flow<Boolean> = flow {
    val time = this@hasPassedFlow
    val now = clock.now()
    emit(time < now)

    if (time > now) {
        delay(time - now)
        emit(true)
    }
}

fun Instant.isInFutureFlow(): Flow<Boolean> = hasPassedFlow().map { !it }