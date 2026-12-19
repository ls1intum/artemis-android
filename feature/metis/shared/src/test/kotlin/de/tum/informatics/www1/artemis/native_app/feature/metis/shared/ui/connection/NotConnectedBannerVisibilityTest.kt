package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.connection

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class NotConnectedBannerVisibilityTest {

    private val isConnected = MutableSharedFlow<Boolean>(replay = 1)

    private fun TestScope.collectVisibility(): List<Boolean> {
        val values = mutableListOf<Boolean>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            isConnected.notConnectedBannerVisible(2.seconds).collect { values += it }
        }
        return values
    }

    @Test
    fun `connected from the start shows no banner`() = runTest {
        val values = collectVisibility()
        isConnected.emit(true)
        advanceTimeBy(10.seconds)
        runCurrent()

        assertEquals(listOf(false), values)
    }

    @Test
    fun `drop shorter than the grace period shows no banner`() = runTest {
        val values = collectVisibility()
        isConnected.emit(true)
        isConnected.emit(false)
        advanceTimeBy(1900.milliseconds)
        isConnected.emit(true)
        advanceTimeBy(10.seconds)
        runCurrent()

        assertEquals(listOf(false), values)
    }

    @Test
    fun `drop of the grace period shows the banner`() = runTest {
        val values = collectVisibility()
        isConnected.emit(true)
        isConnected.emit(false)
        advanceTimeBy(1999.milliseconds)
        runCurrent()
        assertEquals(listOf(false), values)

        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertEquals(listOf(false, true), values)
    }

    @Test
    fun `disconnected from the start shows the banner after the grace period`() = runTest {
        val values = collectVisibility()
        isConnected.emit(false)
        advanceTimeBy(1999.milliseconds)
        runCurrent()
        assertEquals(listOf(false), values)

        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertEquals(listOf(false, true), values)
    }

    @Test
    fun `repeated disconnected values do not postpone the banner`() = runTest {
        val values = collectVisibility()
        isConnected.emit(true)
        isConnected.emit(false)
        advanceTimeBy(1.seconds)
        isConnected.emit(false)
        advanceTimeBy(500.milliseconds)
        isConnected.emit(false)
        advanceTimeBy(500.milliseconds)
        runCurrent()

        assertEquals(listOf(false, true), values)
    }

    @Test
    fun `connect hides the banner at once and restarts the grace period`() = runTest {
        val values = collectVisibility()
        isConnected.emit(false)
        advanceTimeBy(3.seconds)
        runCurrent()
        assertEquals(listOf(false, true), values)

        isConnected.emit(true)
        runCurrent()
        assertEquals(listOf(false, true, false), values)

        isConnected.emit(false)
        advanceTimeBy(1.seconds)
        isConnected.emit(true)
        isConnected.emit(false)
        advanceTimeBy(1999.milliseconds)
        runCurrent()
        assertEquals(listOf(false, true, false), values)

        advanceTimeBy(1.milliseconds)
        runCurrent()
        assertEquals(listOf(false, true, false, true), values)
    }
}
