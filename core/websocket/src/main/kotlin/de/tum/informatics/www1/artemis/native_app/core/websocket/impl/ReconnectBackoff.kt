package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Capped exponential backoff with jitter for reconnecting the websocket.
 * The delays are 1, 2, 4, 8, 16 and then 30 seconds, each varied by up to 20 percent and never above 30 seconds.
 */
class ReconnectBackoff(private val random: Random = Random.Default) {

    companion object {
        private val INITIAL_DELAY = 1.seconds
        private val MAX_DELAY = 30.seconds
        private const val JITTER = 0.2

        // 2^5 seconds already exceeds the cap, so the level never needs to grow further.
        private const val MAX_LEVEL = 5
    }

    private val level = AtomicInteger(0)

    /**
     * Returns the delay before the next attempt and raises the level for the attempt after it.
     */
    fun nextDelay(): Duration {
        val currentLevel = level.getAndUpdate { minOf(it + 1, MAX_LEVEL) }
        val baseDelay = minOf(INITIAL_DELAY * (1 shl currentLevel), MAX_DELAY)
        val jitterFactor = 1 + (random.nextDouble() * 2 - 1) * JITTER
        return minOf(baseDelay * jitterFactor, MAX_DELAY)
    }

    /**
     * Starts again at the initial delay.
     */
    fun reset() {
        level.set(0)
    }
}
