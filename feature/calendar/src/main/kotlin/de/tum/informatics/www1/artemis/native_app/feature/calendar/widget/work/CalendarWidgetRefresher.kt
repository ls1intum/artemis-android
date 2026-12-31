package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionWork
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import de.tum.informatics.www1.artemis.native_app.feature.calendar.service.CalendarService
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetSelection
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetStore
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgets
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.LoadedEvents
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import java.time.YearMonth
import java.time.ZoneId
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/**
 * Loads the events of all widgets of the current account and stores them.
 */
internal class CalendarWidgetRefresher(
    private val sessionGate: SessionGate,
    private val calendarService: CalendarService,
    private val store: CalendarWidgetStore,
    private val widgets: CalendarWidgets,
    private val clock: Clock = Clock.System,
    private val timeZone: () -> ZoneId = ZoneId::systemDefault
) {

    enum class Outcome {
        DONE,
        RETRY
    }

    suspend fun refresh(): Outcome {
        val widgetIds = widgets.installedIds()
        if (widgetIds.isEmpty()) return Outcome.DONE

        // In a process started for this work the session is restored asynchronously.
        if (!sessionGate.awaitReady(SessionWork.SESSION_TIMEOUT)) return Outcome.RETRY
        val session = sessionGate.currentSnapshot() ?: return Outcome.DONE

        val selections = store.states(widgetIds)
            .mapNotNull { (id, state) -> state.selection?.takeIf { it.isOwnedBy(session.token) }?.let { id to it } }
        if (selections.isEmpty()) return Outcome.DONE

        // Widgets of the same course share one request.
        val isEveryCourseLoaded = selections.groupBy { (_, selection) -> selection.courseId }
            .map { (courseId, courseSelections) -> refreshCourse(session, courseId, courseSelections) }
            .all { it }

        widgets.redrawAll()
        return if (isEveryCourseLoaded) Outcome.DONE else Outcome.RETRY
    }

    /**
     * @return false if loading failed and is worth another try.
     */
    private suspend fun refreshCourse(
        session: SessionSnapshot,
        courseId: Long,
        selections: List<Pair<Int, CalendarWidgetSelection>>
    ): Boolean {
        val now = clock.now()
        val response = calendarService.loadEvents(session, courseId, monthsFrom(now), timeZone())
        val isCourseGone = response is NetworkResponse.Failure && response.exception.isCourseGone()

        sessionGate.commitIfCurrent(session.token) {
            selections.forEach { (widgetId, selection) ->
                when {
                    response is NetworkResponse.Response ->
                        store.setLoaded(widgetId, selection, session.token, LoadedEvents(now, response.data))

                    isCourseGone -> store.deselect(widgetId, selection)
                    else -> store.setFailed(widgetId, selection, session.token)
                }
            }
        }
        return response is NetworkResponse.Response || isCourseGone
    }

    /**
     * The current month and the next one, so that there are events ahead at the end of a month, too.
     */
    private fun monthsFrom(now: Instant): List<YearMonth> {
        val month = YearMonth.from(now.toJavaInstant().atZone(timeZone()))
        return listOf(month, month.plusMonths(1))
    }

    /**
     * The course was deleted or the user has left it, another try would not help.
     */
    private fun Exception.isCourseGone(): Boolean =
        this is ClientRequestException && response.status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.NotFound)
}
