package de.tum.informatics.www1.artemis.native_app.feature.calendar.model

import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * The events that the widget shows at one point in time.
 */
data class UpcomingEvents(
    /**
     * The next deadline and all others that follow within two hours.
     */
    val deadlines: List<CalendarEvent>,
    val lecture: CalendarEvent?,
    val tutorial: CalendarEvent?
) {
    /**
     * The event that comes first, the only one a small widget has room for.
     */
    val first: CalendarEvent? = (deadlines.take(1) + listOfNotNull(lecture, tutorial)).minByOrNull { it.start }

    companion object {
        private val DEADLINE_GROUP_DURATION = 2.hours

        fun of(events: List<CalendarEvent>, now: Instant): UpcomingEvents {
            val upcoming = events.filter { it.finish > now }.sortedBy { it.start }
            val deadlines = upcoming.filter { it.type == CalendarEvent.Type.DEADLINE }

            return UpcomingEvents(
                deadlines = deadlines.filter { it.start < deadlines.first().start + DEADLINE_GROUP_DURATION },
                lecture = upcoming.firstOrNull { it.type == CalendarEvent.Type.LECTURE },
                tutorial = upcoming.firstOrNull { it.type == CalendarEvent.Type.TUTORIAL }
            )
        }

        /**
         * The next time at which an event is over, so that [of] returns something else, or null if nothing is upcoming.
         */
        fun nextChange(events: List<CalendarEvent>, now: Instant): Instant? =
            events.map { it.finish }.filter { it > now }.minOrNull()
    }
}
