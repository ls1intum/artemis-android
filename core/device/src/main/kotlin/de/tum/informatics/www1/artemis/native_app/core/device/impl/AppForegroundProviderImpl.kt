package de.tum.informatics.www1.artemis.native_app.core.device.impl

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import de.tum.informatics.www1.artemis.native_app.core.device.AppForegroundProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Follows the lifecycle of the whole process, which is started while at least one activity is started.
 */
class AppForegroundProviderImpl(
    lifecycle: Lifecycle = ProcessLifecycleOwner.get().lifecycle
) : AppForegroundProvider {

    override val isInForeground: Flow<Boolean> = lifecycle.currentStateFlow
        .map { it.isAtLeast(Lifecycle.State.STARTED) }
        .distinctUntilChanged()
}
