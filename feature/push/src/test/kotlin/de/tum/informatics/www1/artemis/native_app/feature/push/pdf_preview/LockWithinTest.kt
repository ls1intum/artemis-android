package de.tum.informatics.www1.artemis.native_app.feature.push.pdf_preview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.withLockWithin
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.coroutines.CoroutineContext

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class LockWithinTest {

    @Test
    fun `the block runs holding the lock, which is released afterwards, also after a failure`() = runTest {
        val mutex = Mutex()

        assertEquals(42, mutex.withLockWithin(1_000L) { assertTrue(mutex.isLocked); 42 })
        assertFalse(mutex.isLocked)
        assertFailsWith<IllegalStateException> { mutex.withLockWithin(1_000L) { error("failed") } }
        assertFalse(mutex.isLocked)
    }

    @Test
    fun `the wait for the lock is bounded`() = runTest {
        val mutex = Mutex()
        mutex.lock()
        var hasRun = false

        assertNull(mutex.withLockWithin(100L) { hasRun = true })

        assertEquals(100L, currentTime)
        assertFalse(hasRun)
        mutex.unlock()
        assertFalse(mutex.isLocked)
    }

    @Test
    fun `a caller cancelled while it waits does not take the lock`() = runTest {
        val mutex = Mutex()
        mutex.lock()
        val waiter = launch { mutex.withLockWithin(1_000L) { } }
        runCurrent()

        waiter.cancel()
        advanceUntilIdle()
        mutex.unlock()

        assertFalse(mutex.isLocked)
    }

    @Test
    fun `a caller cancelled after the lock passed to it but before it ran does not keep the lock`() {
        val dispatcher = ManualDispatcher()
        val mutex = Mutex()
        runBlocking { mutex.lock() }
        val waiter = CoroutineScope(dispatcher).launch { mutex.withLockWithin(60_000L) { } }
        dispatcher.runAll()

        // The lock passes to the waiter, which is cancelled before its continuation runs.
        mutex.unlock()
        waiter.cancel()
        dispatcher.runAll()

        assertTrue(waiter.isCancelled)
        assertFalse(mutex.isLocked)
    }

    /**
     * Runs the dispatched tasks only when the test says so.
     */
    private class ManualDispatcher : CoroutineDispatcher() {
        private val tasks = ArrayDeque<Runnable>()

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            tasks.addLast(block)
        }

        fun runNext() {
            tasks.removeFirst().run()
        }

        fun runAll() {
            while (tasks.isNotEmpty()) runNext()
        }
    }
}
