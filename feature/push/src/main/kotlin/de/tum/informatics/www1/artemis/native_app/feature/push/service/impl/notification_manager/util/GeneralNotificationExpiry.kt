package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import java.time.DateTimeException
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

/**
 * A notification about an exercise is of no use after its due date, the system removes it then. A due date that has
 * passed already when the notification arrives does not remove it, it is still worth seeing once.
 */
internal object GeneralNotificationExpiry {

    private val dateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", Locale.ROOT)

    /**
     * The summer times of Europe, which are no ids of a time zone, unlike "CET" and "UTC".
     */
    private val summerTimes = mapOf(
        "WEST" to ZoneOffset.ofHours(1),
        "CEST" to ZoneOffset.ofHours(2),
        "EEST" to ZoneOffset.ofHours(3)
    )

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
        val due = parse(dueDate.trim()) ?: return null
        return (due - now).inWholeMilliseconds.takeIf { millis -> millis > 0 }
    }

    /**
     * The server writes the date as it is shown in the text of a notification, in the time zone of the course, e.g.
     * "11.03.2026 00:30 CET".
     * @return null if the date is not understood, e.g. because of an ambiguous name of its time zone like "IST".
     */
    private fun parse(dueDate: String): Instant? {
        Instant.parseOrNull(dueDate)?.let { instant -> return instant }
        val (date, time, zone) = dueDate.split(' ').takeIf { parts -> parts.size == 3 } ?: return null
        return try {
            LocalDateTime.parse("$date $time", dateFormat).atZone(zoneOf(zone)).toInstant().toKotlinInstant()
        } catch (_: DateTimeException) {
            null
        }
    }

    /**
     * The names of the time zones are not parsed by the date format, because Android does not know all of them in
     * English, e.g. "CEST".
     */
    private fun zoneOf(name: String): ZoneId = summerTimes[name] ?: ZoneId.of(name)
}
