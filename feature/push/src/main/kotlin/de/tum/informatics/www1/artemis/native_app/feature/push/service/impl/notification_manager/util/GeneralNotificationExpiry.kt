package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import kotlin.time.Instant

/**
 * A notification about an exercise is of no use after its due date, the system removes it then. A due date that has
 * passed already when the notification arrives does not remove it, it is still worth seeing once.
 */
internal object GeneralNotificationExpiry {

    private val typesEndingWithDueDate = setOf(
        GeneralNotificationType.NEW_EXERCISE_NOTIFICATION,
        GeneralNotificationType.EXERCISE_UPDATED_NOTIFICATION,
        GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION
    )

    /**
     * @return the time in milliseconds until the notification is removed, null if it stays.
     */
    fun timeoutMillis(type: GeneralNotificationType, dueDate: String?, now: Instant): Long? {
        if (type !in typesEndingWithDueDate || dueDate.isNullOrBlank()) return null
        val due = try {
            Instant.parse(dueDate)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return (due - now).inWholeMilliseconds.takeIf { millis -> millis > 0 }
    }
}
