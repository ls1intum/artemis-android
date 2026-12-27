package de.tum.informatics.www1.artemis.native_app.core.device

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider.NetworkStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class DeviceTransitionsTest {

    private val networkStatus = MutableSharedFlow<NetworkStatus>(replay = 1)
    private val networkStatusProvider = object : NetworkStatusProvider {
        override val currentNetworkStatus: Flow<NetworkStatus> = networkStatus
    }

    private val foreground = MutableStateFlow(true)
    private val appForegroundProvider = object : AppForegroundProvider {
        override val isInForeground: Flow<Boolean> = foreground
    }

    @Test
    fun `internet after unavailable counts as regained`() = runTest(UnconfinedTestDispatcher()) {
        networkStatus.emit(NetworkStatus.Internet)
        var count = 0
        val job = launch { networkStatusProvider.internetRegained().collect { count++ } }

        networkStatus.emit(NetworkStatus.Unavailable)
        networkStatus.emit(NetworkStatus.Internet)

        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun `replayed internet and repeated internet do not count as regained`() = runTest(UnconfinedTestDispatcher()) {
        networkStatus.emit(NetworkStatus.Internet)
        var count = 0
        val job = launch { networkStatusProvider.internetRegained().collect { count++ } }

        networkStatus.emit(NetworkStatus.Internet)

        assertEquals(0, count)
        job.cancel()
    }

    @Test
    fun `replayed unavailable followed by internet counts as regained`() = runTest(UnconfinedTestDispatcher()) {
        networkStatus.emit(NetworkStatus.Unavailable)
        var count = 0
        val job = launch { networkStatusProvider.internetRegained().collect { count++ } }

        networkStatus.emit(NetworkStatus.Internet)

        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun `return to foreground after background is reported once`() = runTest(UnconfinedTestDispatcher()) {
        var count = 0
        val job = launch { appForegroundProvider.returnsToForeground().collect { count++ } }

        foreground.value = false
        foreground.value = true

        assertEquals(1, count)
        job.cancel()
    }

    @Test
    fun `foreground state at collection start is not a return`() = runTest(UnconfinedTestDispatcher()) {
        foreground.value = false
        var count = 0
        val job = launch { appForegroundProvider.returnsToForeground().collect { count++ } }

        assertEquals(0, count)

        foreground.value = true
        assertEquals(1, count)
        job.cancel()
    }
}
