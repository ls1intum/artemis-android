package de.tum.informatics.www1.artemis.native_app.core.device.impl

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class AppForegroundProviderImplTest {

    private val owner = object : LifecycleOwner {
        override val lifecycle: Lifecycle get() = registry
    }
    private val registry: LifecycleRegistry = LifecycleRegistry.createUnsafe(owner)

    @Test
    fun `foreground follows started and stopped`() = runTest(UnconfinedTestDispatcher()) {
        registry.currentState = Lifecycle.State.CREATED
        val provider = AppForegroundProviderImpl(registry)
        val states = mutableListOf<Boolean>()
        val job = launch { provider.isInForeground.collect { states += it } }

        registry.currentState = Lifecycle.State.STARTED
        registry.currentState = Lifecycle.State.RESUMED
        registry.currentState = Lifecycle.State.CREATED

        assertEquals(listOf(false, true, false), states)
        job.cancel()
    }
}
