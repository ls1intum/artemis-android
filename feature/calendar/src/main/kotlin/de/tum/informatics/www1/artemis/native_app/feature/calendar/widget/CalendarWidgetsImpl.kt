package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.util.Log
import androidx.glance.appwidget.GlanceAppWidgetManager
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.UpcomingEvents
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal class CalendarWidgetsImpl(
    private val context: Context,
    private val store: CalendarWidgetStore,
    private val scheduler: CalendarWidgetScheduler,
    private val clock: Clock = Clock.System
) : CalendarWidgets {

    override fun installedIds(): List<Int> {
        // Null on devices that do not support widgets, although the platform type hides it.
        val manager: AppWidgetManager? = AppWidgetManager.getInstance(context)
        return manager
            ?.getAppWidgetIds(ComponentName(context, CalendarWidgetReceiver::class.java))
            ?.toList()
            .orEmpty()
    }

    override suspend fun redrawAll() {
        val widgetIds = installedIds()
        if (widgetIds.isEmpty()) return

        val glanceManager = GlanceAppWidgetManager(context)
        widgetIds.forEach { widgetId ->
            try {
                CalendarWidget().update(context, glanceManager.getGlanceIdBy(widgetId))
            } catch (e: IllegalArgumentException) {
                // The widget was removed after the ids were read. The others still have to be drawn.
                Log.d(TAG, "Widget $widgetId does not exist anymore", e)
            }
        }

        val now = clock.now()
        val nextRedraw = nextRedraw(store.states(widgetIds).values, now) ?: return
        // Last, because it replaces the work that may be running this.
        scheduler.redrawIn(nextRedraw - now)
    }

    companion object {
        private const val TAG = "CalendarWidgets"

        /**
         * The next time at which an event is over or a widget has to say that its events are old.
         */
        fun nextRedraw(states: Collection<CalendarWidgetState>, now: Instant): Instant? = states
            .mapNotNull { it.content?.loaded }
            .flatMap { loaded ->
                listOfNotNull(
                    // A minute later, so that the event is certainly over.
                    UpcomingEvents.nextChange(loaded.events, now)?.plus(1.minutes),
                    (loaded.loadedAt + CalendarWidgetUiState.STALE_AFTER).takeIf { it > now }
                )
            }
            .minOrNull()
    }
}
