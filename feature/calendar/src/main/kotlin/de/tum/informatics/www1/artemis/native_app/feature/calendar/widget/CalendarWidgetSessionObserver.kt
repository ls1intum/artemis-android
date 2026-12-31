package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.time.Clock

/**
 * Keeps the widgets on the home screen in line with the session, from the start of the process on.
 */
class CalendarWidgetSessionObserver internal constructor(
    private val sessionGate: SessionGate,
    private val store: CalendarWidgetStore,
    private val widgets: CalendarWidgets,
    private val scheduler: CalendarWidgetScheduler,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val clock: Clock = Clock.System
) {

    fun start() {
        scope.launch {
            sessionGate.sessions
                // New credentials of the same session change nothing for the widgets.
                .map { it?.token }
                .distinctUntilChanged()
                .collect(::updateWidgets)
        }
    }

    /**
     * The widgets are optional, a failure must not end the app. The next session is still observed.
     */
    private suspend fun updateWidgets(token: SessionToken?) {
        try {
            onSession(token)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not update the calendar widgets", e)
        }
    }

    /**
     * Also draws the widgets for the first session of the process. If the process ended before the widgets were
     * drawn for the end of a session, they would otherwise still show its events.
     */
    private suspend fun onSession(token: SessionToken?) {
        val widgetIds = widgets.installedIds()
        if (widgetIds.isEmpty()) return

        scheduler.startPeriodicRefresh()
        widgets.redrawAll()
        if (token != null && store.states(widgetIds).values.any { needsRefresh(it, token) }) {
            scheduler.refreshNow()
        }
    }

    private fun needsRefresh(state: CalendarWidgetState, token: SessionToken): Boolean {
        if (state.selection?.isOwnedBy(token) != true) return false
        val loaded = state.content?.takeIf { it.isLoadedBy(token) }?.loaded ?: return true
        return loaded.loadedAt + CalendarWidgetScheduler.REFRESH_INTERVAL <= clock.now()
    }

    private companion object {
        const val TAG = "CalendarWidgetSessionObserver"
    }
}
