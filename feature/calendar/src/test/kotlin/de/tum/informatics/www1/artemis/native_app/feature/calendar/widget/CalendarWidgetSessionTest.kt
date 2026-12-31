package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetSessionTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = CalendarWidgetStore(InMemoryPreferences())
    private val widgets = FakeWidgets(listOf(1))
    private val clock = FakeClock()
    private val scheduler = CalendarWidgetScheduler(context)
    private val cleanup = CalendarWidgetSessionCleanup(store, scheduler)

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    private fun isPlanned(name: String): Boolean = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork(name).get()
        .any { it.state == WorkInfo.State.ENQUEUED }

    private fun startObserver(gate: TestSessionGate, scope: CoroutineScope) =
        CalendarWidgetSessionObserver(gate.gate, store, widgets, scheduler, scope, clock).start()

    private suspend fun state() = store.states(listOf(1)).getValue(1)

    private suspend fun load(token: SessionToken) {
        store.select(1, selection(token))
        store.setLoaded(1, selection(token), token, LoadedEvents(NOW, listOf(DEADLINE)))
    }

    @Test
    fun `the end of a session removes the events and keeps the course`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope, cleanups = listOf(cleanup))
        val token = gate.login().token
        load(token)
        scheduler.startPeriodicRefresh()
        scheduler.refreshNow()

        gate.logout()

        assertEquals(CalendarWidgetState(selection(token), content = null), state())
        assertFalse(isPlanned(CalendarWidgetScheduler.REFRESH))
        assertTrue(isPlanned(CalendarWidgetScheduler.PERIODIC_REFRESH))
    }

    @Test
    fun `a hard purge also removes the course`() = runTest(UnconfinedTestDispatcher()) {
        load(SessionToken("https://artemis.example/", "user", 1))

        cleanup.hardPurge()

        assertEquals(CalendarWidgetState(), state())
    }

    @Test
    fun `the widgets are drawn for the first session and for every change`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope, cleanups = listOf(cleanup))
        startObserver(gate, backgroundScope)
        assertEquals(1, widgets.redrawCount)

        val session = gate.login()
        assertEquals(2, widgets.redrawCount)

        gate.gate.renew(session, jwt = session.token.loginName)
        assertEquals(2, widgets.redrawCount)

        gate.logout()
        assertEquals(3, widgets.redrawCount)
    }

    @Test
    fun `the widgets are drawn when the session ended although a cleanup before them failed`() =
        runTest(UnconfinedTestDispatcher()) {
            val failing = object : SessionEndCleanup {
                override val id = "failing"
                override val order = 1
                override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) = error("Lorem")
                override suspend fun hardPurge() = Unit
            }
            val gate = TestSessionGate(backgroundScope, cleanups = listOf(failing, cleanup))
            load(gate.login().token)
            startObserver(gate, backgroundScope)

            gate.logout()

            assertEquals(2, widgets.redrawCount)
            assertNull(state().content)
        }

    @Test
    fun `the events are loaded on start only if they are old or missing`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope)
        load(gate.login().token)

        startObserver(gate, backgroundScope)
        assertFalse(isPlanned(CalendarWidgetScheduler.REFRESH))

        clock.now = NOW + 12.hours
        startObserver(gate, backgroundScope)
        assertTrue(isPlanned(CalendarWidgetScheduler.REFRESH))
    }

    @Test
    fun `nothing is loaded for the course of another account`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope)
        load(gate.login().token.copy(loginName = "other"))

        startObserver(gate, backgroundScope)

        assertFalse(isPlanned(CalendarWidgetScheduler.REFRESH))
    }

    @Test
    fun `nothing is planned without a widget`() = runTest(UnconfinedTestDispatcher()) {
        widgets.ids = emptyList()
        val gate = TestSessionGate(backgroundScope)
        gate.login()

        startObserver(gate, backgroundScope)

        assertEquals(0, widgets.redrawCount)
        assertFalse(isPlanned(CalendarWidgetScheduler.PERIODIC_REFRESH))
    }

    @Test
    fun `a failure while drawing does not end the observation`() = runTest(UnconfinedTestDispatcher()) {
        widgets.onRedraw = { error("Lorem") }
        val gate = TestSessionGate(backgroundScope)

        startObserver(gate, backgroundScope)
        assertEquals(1, widgets.redrawCount)

        widgets.onRedraw = {}
        load(gate.login().token)
        assertEquals(2, widgets.redrawCount)
    }

    @Test
    fun `a new redraw replaces the planned one`() {
        scheduler.redrawIn(5.hours)
        scheduler.redrawIn(1.hours)

        val planned = WorkManager.getInstance(context).getWorkInfosForUniqueWork(CalendarWidgetScheduler.REDRAW).get()
        assertEquals(1.hours.inWholeMilliseconds, planned.single().initialDelayMillis)
        assertNotNull(planned.single { it.state == WorkInfo.State.ENQUEUED })
    }
}
