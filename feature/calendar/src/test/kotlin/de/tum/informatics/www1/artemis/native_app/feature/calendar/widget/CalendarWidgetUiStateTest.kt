package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@Category(UnitTest::class)
class CalendarWidgetUiStateTest {

    private val token = SessionToken("https://artemis.example/", "user", 2)
    private val loaded = CalendarWidgetState(
        selection = selection(token),
        content = CalendarWidgetContent(token, LoadedEvents(NOW, listOf(DEADLINE)))
    )

    @Test
    fun `signed out comes before everything else`() {
        assertEquals(CalendarWidgetUiState.SignedOut, CalendarWidgetUiState.of(null, loaded, NOW))
        assertEquals(CalendarWidgetUiState.SignedOut, CalendarWidgetUiState.of(null, CalendarWidgetState(), NOW))
    }

    @Test
    fun `without an own course, one has to be chosen`() {
        assertEquals(CalendarWidgetUiState.ChooseCourse, CalendarWidgetUiState.of(token, CalendarWidgetState(), NOW))
        for (other in listOf(token.copy(loginName = "other"), token.copy(serverUrl = "https://other.example/"))) {
            assertEquals(CalendarWidgetUiState.ChooseCourse, CalendarWidgetUiState.of(other, loaded, NOW))
        }
    }

    @Test
    fun `the events of an earlier login are not shown`() {
        val state = CalendarWidgetUiState.of(token.copy(generation = 3), loaded, NOW)

        assertEquals(CalendarWidgetUiState.Loading("Ipsum"), state)
    }

    @Test
    fun `a failure without events is shown`() {
        val state = loaded.copy(content = CalendarWidgetContent(token, loaded = null))

        assertEquals(CalendarWidgetUiState.Failed("Ipsum"), CalendarWidgetUiState.of(token, state, NOW))
    }

    @Test
    fun `events are marked as old after a day`() {
        val recent = CalendarWidgetUiState.of(token, loaded, NOW + 23.hours)
        val old = CalendarWidgetUiState.of(token, loaded, NOW + 24.hours)

        assertNull(assertIs<CalendarWidgetUiState.Content>(recent).staleSince)
        assertEquals(NOW, assertIs<CalendarWidgetUiState.Content>(old).staleSince)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a widget that is being drawn follows the end of the session`() = runTest(UnconfinedTestDispatcher()) {
        val tokens = MutableStateFlow<SessionToken?>(token)
        val shown = mutableListOf<CalendarWidgetUiState>()
        backgroundScope.launch {
            CalendarWidget.uiStates(tokens, MutableStateFlow(loaded), MutableStateFlow(NOW)).toList(shown)
        }

        tokens.value = null

        assertEquals(CalendarWidgetUiState.SignedOut, shown.last())
    }

    @Test
    fun `the widgets are drawn again after the next event, or when the events become old`() {
        val states = listOf(loaded, CalendarWidgetState())
        val afterEvent = CalendarWidgetsImpl.nextRedraw(states, NOW)
        assertEquals(DEADLINE.start + 1.minutes, afterEvent)

        assertEquals(NOW + 24.hours, CalendarWidgetsImpl.nextRedraw(states, afterEvent!!))
        assertNull(CalendarWidgetsImpl.nextRedraw(states, NOW + 24.hours))
        assertNull(CalendarWidgetsImpl.nextRedraw(emptyList(), NOW))
    }

    @Test
    fun `the events around a redraw follow one after another`() {
        val events = listOf(DEADLINE, CalendarEvent(CalendarEvent.Type.LECTURE, "Dolor", NOW + 4.hours, NOW + 5.hours))
        val states = listOf(loaded.copy(content = CalendarWidgetContent(token, LoadedEvents(NOW, events))))

        val first = CalendarWidgetsImpl.nextRedraw(states, NOW)!!
        assertEquals(NOW + 3.hours + 1.minutes, first)
        assertEquals(NOW + 5.hours + 1.minutes, CalendarWidgetsImpl.nextRedraw(states, first))
    }
}
