package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.app.Application
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.testing.unit.GlanceAppWidgetUnitTest
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent.Type
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.UpcomingEvents
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetViewTest {

    private val small = DpSize(150.dp, 150.dp)
    private val medium = DpSize(320.dp, 150.dp)

    private val lecture = CalendarEvent(Type.LECTURE, "Dolor", NOW + 1.hours, NOW + 2.hours)
    private val tutorial = CalendarEvent(Type.TUTORIAL, "Sit", NOW + 5.hours, NOW + 6.hours)

    private fun content(vararg events: CalendarEvent, isStale: Boolean = false) = CalendarWidgetUiState.Content(
        courseId = 3,
        courseTitle = "Ipsum",
        token = SessionToken("https://artemis.example/", "user", 1),
        events = UpcomingEvents.of(events.toList(), NOW),
        staleSince = NOW.takeIf { isStale }
    )

    private fun show(state: CalendarWidgetUiState, size: DpSize, check: GlanceAppWidgetUnitTest.() -> Unit) =
        // The first test also starts Robolectric and Compose, which takes longer than the default on a busy computer
        runGlanceAppWidgetUnitTest(timeout = 60.seconds) {
            setContext(ApplicationProvider.getApplicationContext<Application>())
            setAppWidgetSize(size)
            provideComposable { CalendarWidgetView(widgetId = 1, uiState = state) }
            check()
        }

    private fun GlanceAppWidgetUnitTest.assertShown(vararg texts: String) =
        texts.forEach { onNode(hasText(it)).assertExists() }

    private fun GlanceAppWidgetUnitTest.assertNotShown(vararg texts: String) =
        texts.forEach { onNode(hasText(it)).assertDoesNotExist() }

    @Test
    fun `the small widget shows only what comes first`() = show(content(DEADLINE, lecture, tutorial), small) {
        assertShown("Ipsum", "Next Lecture", "Dolor")
        assertNotShown("Due Soon", "Lorem", "Next Tutorial", "Sit")
    }

    @Test
    fun `the medium widget shows all three`() = show(content(DEADLINE, lecture, tutorial), medium) {
        assertShown("Ipsum", "Due Soon", "Lorem", "Next Lecture", "Dolor", "Next Tutorial", "Sit")
    }

    @Test
    fun `at most three deadlines are listed`() {
        val deadlines = (1..5).map { DEADLINE.copy(title = "Amet $it", start = DEADLINE.start + it.minutes) }

        show(content(*deadlines.toTypedArray()), small) {
            assertShown("Amet 1", "Amet 2", "Amet 3", "+ 2 more")
            assertNotShown("Amet 4", "Amet 5")
        }
    }

    @Test
    @Config(qualifiers = "de")
    fun `the texts are translated`() = show(content(DEADLINE), small) {
        assertShown("Bald fällig")
    }

    @Test
    fun `old events are marked`() {
        show(content(DEADLINE, isStale = true), small) { assertShown("As of") }
        show(content(isStale = true), small) { assertShown("As of") }
        show(content(DEADLINE), small) { assertNotShown("As of") }
    }

    @Test
    fun `every other state has its own text`() {
        show(content(), small) { assertShown("Ipsum", "No upcoming events") }
        show(CalendarWidgetUiState.Loading("Ipsum"), small) { assertShown("Ipsum", "Loading events") }
        show(CalendarWidgetUiState.Failed("Ipsum"), small) { assertShown("Ipsum", "Tap to try again") }
        show(CalendarWidgetUiState.ChooseCourse, small) { assertShown("Tap to choose a course") }
        show(CalendarWidgetUiState.SignedOut, small) { assertShown("Not signed in") }
    }
}
