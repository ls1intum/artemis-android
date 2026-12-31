package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Runs [block] holding the mutex, waiting at most [timeoutMillis] for it. The lock is released whatever happens once it
 * was taken: the timeout and a cancellation can also end the wait right after the lock was passed to the caller.
 * @return the result of [block], null if the lock was not taken in time.
 */
internal suspend fun <T> Mutex.withLockWithin(timeoutMillis: Long, block: suspend () -> T): T? {
    var isLocked = false
    try {
        withTimeoutOrNull(timeoutMillis) {
            lock()
            // Recorded without a suspension in between, so that a lock that was taken is always released below.
            isLocked = true
        }
        if (!isLocked) return null
        return block()
    } finally {
        if (isLocked) unlock()
    }
}
