package de.tum.informatics.www1.artemis.native_app.feature.calendar.model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent.Type
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@Category(UnitTest::class)
class UpcomingEventsTest {

    private val now = Instant.parse("2026-12-31T22:00:00Z")

    private fun event(type: Type, title: String, startsIn: Int, lasts: Int? = null) = CalendarEvent(
        type = type,
        title = title,
        start = now + startsIn.hours,
        end = lasts?.let { now + (startsIn + it).hours }
    )

    @Test
    fun `the deadlines within two hours of the next one are grouped`() {
        val events = listOf(
            event(Type.DEADLINE, "c", startsIn = 5),
            event(Type.DEADLINE, "b", startsIn = 4),
            event(Type.DEADLINE, "a", startsIn = 3)
        )

        assertEquals(listOf("a", "b"), UpcomingEvents.of(events, now).deadlines.map { it.title })
    }

    @Test
    fun `an event is upcoming until its end`() {
        val lecture = event(Type.LECTURE, "Lorem", startsIn = -1, lasts = 2)

        assertEquals(lecture, UpcomingEvents.of(listOf(lecture), now).lecture)
        assertNull(UpcomingEvents.of(listOf(lecture), now + 1.hours).lecture)
    }

    @Test
    fun `a past deadline makes room for the next one`() {
        val events = listOf(event(Type.DEADLINE, "a", startsIn = 1), event(Type.DEADLINE, "b", startsIn = 4))

        assertEquals(listOf("b"), UpcomingEvents.of(events, now + 1.hours).deadlines.map { it.title })
    }

    @Test
    fun `the first event is the one that starts first, whatever its type`() {
        val lecture = event(Type.LECTURE, "Lorem", startsIn = 2, lasts = 1)
        val tutorial = event(Type.TUTORIAL, "Ipsum", startsIn = 1, lasts = 1)
        val deadline = event(Type.DEADLINE, "Dolor", startsIn = 3)

        val upcoming = UpcomingEvents.of(listOf(deadline, lecture, tutorial), now)

        assertEquals(tutorial, upcoming.first)
        assertEquals(lecture, upcoming.lecture)
    }

    @Test
    fun `nothing is upcoming without events`() {
        val upcoming = UpcomingEvents.of(emptyList(), now)

        assertEquals(UpcomingEvents(emptyList(), null, null), upcoming)
        assertNull(upcoming.first)
        assertNull(UpcomingEvents.nextChange(emptyList(), now))
    }

    @Test
    fun `the changes follow one after another, also across the turn of the year`() {
        val events = listOf(
            event(Type.LECTURE, "Lorem", startsIn = 1, lasts = 3),
            event(Type.DEADLINE, "Ipsum", startsIn = 2)
        )

        assertEquals(now + 2.hours, UpcomingEvents.nextChange(events, now))
        assertEquals(now + 4.hours, UpcomingEvents.nextChange(events, now + 2.hours))
        // Late work continues from the actual time.
        assertNull(UpcomingEvents.nextChange(events, now + 4.hours + 30.minutes))
    }
}
