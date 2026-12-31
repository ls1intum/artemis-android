package de.tum.informatics.www1.artemis.native_app.feature.calendar.service.impl

import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * [type] is a plain string, so that a type this version does not know does not fail the whole response.
 */
@Serializable
internal data class CalendarEventDto(
    val type: String,
    val title: String,
    val startDate: Instant,
    val endDate: Instant? = null
) {
    /**
     * The release, start, due and assessment due dates of an exercise are events of the same type. The server tells
     * them apart only by a prefix in the title, in the requested language. A synchronized quiz is a single event from
     * its start to its end, without a prefix.
     * @return null for events the widget does not show: exams, and dates of an exercise that are not its deadline.
     */
    fun toCalendarEvent(): CalendarEvent? = when (type) {
        "LECTURE" -> toCalendarEvent(CalendarEvent.Type.LECTURE)
        "TUTORIAL" -> toCalendarEvent(CalendarEvent.Type.TUTORIAL)
        "QUIZ_EXERCISE" -> if (endDate != null) toCalendarEvent(CalendarEvent.Type.DEADLINE) else toDeadline()
        "TEXT_EXERCISE", "MODELING_EXERCISE", "PROGRAMMING_EXERCISE", "FILE_UPLOAD_EXERCISE" -> toDeadline()
        else -> null
    }

    private fun toDeadline(): CalendarEvent? =
        if (title.startsWith(DUE_PREFIX)) {
            toCalendarEvent(CalendarEvent.Type.DEADLINE).copy(title = title.removePrefix(DUE_PREFIX))
        } else null

    private fun toCalendarEvent(type: CalendarEvent.Type) = CalendarEvent(type, title, startDate, endDate)

    companion object {
        /**
         * The language of the request, which [DUE_PREFIX] depends on.
         */
        const val LANGUAGE = "ENGLISH"

        private const val DUE_PREFIX = "Due: "
    }
}
