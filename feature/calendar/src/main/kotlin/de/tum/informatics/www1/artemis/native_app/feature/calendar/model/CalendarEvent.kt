package de.tum.informatics.www1.artemis.native_app.feature.calendar.model

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * An event of a course that the widget can show.
 */
@Serializable
data class CalendarEvent(
    val type: Type,
    val title: String,
    val start: Instant,
    val end: Instant? = null
) {
    /**
     * The time from which on the event is over.
     */
    val finish: Instant get() = end ?: start

    enum class Type {
        /**
         * The due date of an exercise, or a synchronized quiz from its start to its end.
         */
        DEADLINE,
        LECTURE,
        TUTORIAL
    }
}
