package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class CalendarWidgetReceiver : GlanceAppWidgetReceiver(), KoinComponent {

    private val scheduler: CalendarWidgetScheduler by inject()

    override val glanceAppWidget: GlanceAppWidget = CalendarWidget()

    /**
     * The first widget was added.
     */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        scheduler.startPeriodicRefresh()
    }

    /**
     * The last widget was removed.
     */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        scheduler.cancelAll()
    }
}
