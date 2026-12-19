package de.tum.informatics.www1.artemis.native_app.device.test

import de.tum.informatics.www1.artemis.native_app.core.device.AppForegroundProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

class AppForegroundProviderStub : AppForegroundProvider {
    override val isInForeground: Flow<Boolean> = flowOf(true)
}
