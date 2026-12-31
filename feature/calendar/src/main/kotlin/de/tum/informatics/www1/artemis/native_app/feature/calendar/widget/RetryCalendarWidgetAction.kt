package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Loads the events again after the first attempt has failed. The widget shows that it is loading meanwhile.
 */
internal class RetryCalendarWidgetAction : ActionCallback, KoinComponent {

    private val store: CalendarWidgetStore by inject()
    private val widgets: CalendarWidgets by inject()
    private val scheduler: CalendarWidgetScheduler by inject()

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        store.clearContent(GlanceAppWidgetManager(context).getAppWidgetId(glanceId))
        // The widget follows the store only shortly after it was drawn.
        widgets.redrawAll()
        scheduler.refreshNow()
    }
}
