package de.tum.informatics.www1.artemis.native_app.core.ui.date

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import de.tum.informatics.www1.artemis.native_app.core.common.hasPassedFlow
import kotlin.time.Clock
import kotlin.time.Instant

@Composable
fun Instant.hasPassed(clock: Clock = Clock.System): Boolean {
    return remember(this, clock) { this.hasPassedFlow(clock) }
        .collectAsState(initial = this < clock.now())
        .value
}

@Composable
fun Instant.isInFuture(): Boolean {
    return !hasPassed()
}