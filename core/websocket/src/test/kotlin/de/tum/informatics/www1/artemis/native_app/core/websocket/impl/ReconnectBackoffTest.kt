package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

@Category(UnitTest::class)
class ReconnectBackoffTest {

    /**
     * Returns the given value for every random double, so the jitter factor is 1 + (2 * value - 1) * 0.2.
     */
    private class FixedRandom(private val value: Double) : Random() {
        override fun nextBits(bitCount: Int): Int = 0
        override fun nextDouble(): Double = value
    }

    @Test
    fun `delays double from one second and are capped at thirty seconds`() {
        val backoff = ReconnectBackoff(FixedRandom(0.5))

        val delays = List(8) { backoff.nextDelay() }

        assertEquals(
            listOf(1, 2, 4, 8, 16, 30, 30, 30).map { it.seconds },
            delays
        )
    }

    @Test
    fun `jitter stays within twenty percent`() {
        val low = ReconnectBackoff(FixedRandom(0.0))
        val high = ReconnectBackoff(FixedRandom(0.999_999))

        assertEquals(0.8.seconds, low.nextDelay())
        val highFirst = high.nextDelay()
        assertTrue(highFirst > 1.19.seconds && highFirst <= 1.2.seconds)
    }

    @Test
    fun `jitter never exceeds the cap`() {
        val backoff = ReconnectBackoff(FixedRandom(0.999_999))

        val delays = List(10) { backoff.nextDelay() }

        assertTrue(delays.all { it <= 30.seconds })
        assertEquals(30.seconds, delays.last())
    }

    @Test
    fun `reset starts again at one second`() {
        val backoff = ReconnectBackoff(FixedRandom(0.5))
        repeat(4) { backoff.nextDelay() }

        backoff.reset()

        assertEquals(1.seconds, backoff.nextDelay())
    }

    @Test
    fun `many failures do not overflow`() {
        val backoff = ReconnectBackoff(FixedRandom(0.5))

        repeat(1_000) { backoff.nextDelay() }

        assertEquals(30.seconds, backoff.nextDelay())
    }
}
