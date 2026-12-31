package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * How long the handling of a push waits for the picture of its notification, which is posted without it before. The
 * system keeps the app running while a push is handled, but the next push has to wait for it. A picture that takes longer
 * is still shown if the app keeps running.
 */
internal val PICTURE_WAIT: Duration = 3.seconds

private const val SHOWN_ATTEMPTS = 5

private val SHOWN_INTERVAL = 200.milliseconds

internal suspend fun Job.joinAtMost(timeout: Duration) {
    withContext(Dispatchers.Default) {
        withTimeoutOrNull(timeout) { join() }
    }
}

/**
 * A notification may only be updated with its picture while it is shown, an update would bring back a dismissed one. The
 * system lists a posted notification only a moment later, so one that is missing is looked up again.
 */
internal suspend fun ActiveNotificationsProvider.awaitShown(notificationId: Int): Boolean {
    repeat(SHOWN_ATTEMPTS) { attempt ->
        if (attempt > 0) delay(SHOWN_INTERVAL)
        if (isShown(notificationId)) return true
    }
    return false
}

internal fun ActiveNotificationsProvider.isShown(notificationId: Int): Boolean =
    activeNotifications().any { shown -> shown.tag == null && shown.id == notificationId }
