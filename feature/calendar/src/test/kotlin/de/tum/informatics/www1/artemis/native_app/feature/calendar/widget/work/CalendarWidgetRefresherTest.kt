package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import de.tum.informatics.www1.artemis.native_app.feature.calendar.service.CalendarService
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetContent
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetState
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetStore
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.DEADLINE
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.FakeClock
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.FakeWidgets
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.InMemoryPreferences
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.LoadedEvents
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.NOW
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.selection
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetRefresher.Outcome
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetRefresherTest {

    private data class Request(val session: SessionSnapshot, val courseId: Long, val months: List<YearMonth>)

    private val requests = mutableListOf<Request>()
    private var whileLoading: suspend () -> Unit = {}
    private var response: NetworkResponse<List<CalendarEvent>> = NetworkResponse.Response(listOf(DEADLINE))

    private val service = object : CalendarService {
        override suspend fun loadEvents(
            session: SessionSnapshot,
            courseId: Long,
            months: List<YearMonth>,
            timeZone: ZoneId
        ): NetworkResponse<List<CalendarEvent>> {
            requests += Request(session, courseId, months)
            whileLoading()
            return response
        }
    }

    private val store = CalendarWidgetStore(InMemoryPreferences())
    private val widgets = FakeWidgets(listOf(1, 2))
    private val clock = FakeClock()

    private fun refresher(gate: TestSessionGate) =
        CalendarWidgetRefresher(gate.gate, service, store, widgets, clock) { ZoneId.of("Europe/Berlin") }

    private fun run(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = block)

    private suspend fun state(widgetId: Int): CalendarWidgetState = store.states(listOf(widgetId)).getValue(widgetId)

    private fun httpError(status: HttpStatusCode): Exception = runBlocking {
        assertFailsWith<ClientRequestException> {
            HttpClient(MockEngine { respond("", status) }) { expectSuccess = true }.get("https://artemis.example/")
        }
    }

    @Test
    fun `widgets of the same course share one request for this month and the next one`() = run {
        val gate = TestSessionGate(backgroundScope)
        val session = gate.login()
        store.select(1, selection(session.token, revision = "a"))
        store.select(2, selection(session.token, revision = "b"))

        assertEquals(Outcome.DONE, refresher(gate).refresh())

        // It is already January in Berlin.
        assertEquals(listOf(Request(session, 3, listOf(YearMonth.of(2027, 1), YearMonth.of(2027, 2)))), requests)
        val expected = CalendarWidgetContent(session.token, LoadedEvents(NOW, listOf(DEADLINE)))
        assertEquals(expected, state(1).content)
        assertEquals(expected, state(2).content)
        assertEquals(1, widgets.redrawCount)
    }

    @Test
    fun `nothing is loaded when signed out, without a widget or for the course of another account`() = run {
        val gate = TestSessionGate(backgroundScope)
        assertEquals(Outcome.DONE, refresher(gate).refresh())

        val session = gate.login("user")
        store.select(1, selection(session.token.copy(loginName = "other")))
        store.select(2, selection(session.token.copy(serverUrl = "https://other.example/")))
        store.select(3, selection(session.token))
        assertEquals(Outcome.DONE, refresher(gate).refresh())

        assertEquals(emptyList(), requests)
    }

    @Test
    fun `a session that is not restored yet is tried again`() = run {
        val gate = TestSessionGate(backgroundScope, recovery = CompletableDeferred())

        assertEquals(Outcome.RETRY, refresher(gate).refresh())
    }

    @Test
    fun `a response is dropped when the session has ended meanwhile`() = run {
        val gate = TestSessionGate(backgroundScope)
        val session = gate.login()
        store.select(1, selection(session.token))
        whileLoading = { gate.logout() }

        refresher(gate).refresh()

        assertNull(state(1).content)
    }

    @Test
    fun `a response is dropped when another account of the same server has signed in meanwhile`() = run {
        val gate = TestSessionGate(backgroundScope)
        val session = gate.login("user")
        store.select(1, selection(session.token))
        whileLoading = {
            gate.logout()
            gate.login("other")
        }

        refresher(gate).refresh()

        assertNull(state(1).content)
    }

    @Test
    fun `a response is dropped when the course was chosen again or the widget was removed meanwhile`() = run {
        val gate = TestSessionGate(backgroundScope)
        val session = gate.login()
        store.select(1, selection(session.token, revision = "a"))
        store.select(2, selection(session.token, revision = "b"))
        whileLoading = {
            store.select(1, selection(session.token, revision = "c"))
            store.delete(2)
        }

        refresher(gate).refresh()

        assertNull(state(1).content)
        assertEquals(CalendarWidgetState(), state(2))
    }

    @Test
    fun `a failure keeps the events of this session`() = run {
        val gate = TestSessionGate(backgroundScope)
        val session = gate.login()
        store.select(1, selection(session.token))
        refresher(gate).refresh()

        clock.now = NOW + 12.hours
        response = NetworkResponse.Failure(IOException())
        assertEquals(Outcome.RETRY, refresher(gate).refresh())

        assertEquals(LoadedEvents(NOW, listOf(DEADLINE)), state(1).content?.loaded)
    }

    @Test
    fun `a failure without earlier events is stored`() = run {
        val gate = TestSessionGate(backgroundScope)
        val session = gate.login()
        store.select(1, selection(session.token))
        response = NetworkResponse.Failure(IOException())

        assertEquals(Outcome.RETRY, refresher(gate).refresh())

        assertEquals(CalendarWidgetContent(session.token, loaded = null), state(1).content)
        assertEquals(1, widgets.redrawCount)
    }

    @Test
    fun `a course the user cannot open anymore has to be chosen again`() = run {
        val gate = TestSessionGate(backgroundScope)
        val session = gate.login()

        for (status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.NotFound)) {
            store.select(1, selection(session.token))
            response = NetworkResponse.Failure(httpError(status))

            assertEquals(Outcome.DONE, refresher(gate).refresh())
            assertEquals(CalendarWidgetState(), state(1))
        }
    }
}
