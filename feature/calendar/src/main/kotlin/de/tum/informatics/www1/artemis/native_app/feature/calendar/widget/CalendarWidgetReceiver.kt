package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.content.Context
import android.content.Intent
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Duration

class CalendarWidgetReceiver : GlanceAppWidgetReceiver(), KoinComponent {

    private val widgets: CalendarWidgets by inject()
    private val scheduler: CalendarWidgetScheduler by inject()

    override val glanceAppWidget: GlanceAppWidget = CalendarWidget()

    /**
     * The widgets show local times as text, so they have to be drawn again in a new time zone.
     */
    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        // Also received without any widget.
        if (intent.action == Intent.ACTION_TIMEZONE_CHANGED && widgets.installedIds().isNotEmpty()) {
            scheduler.redrawIn(Duration.ZERO)
        }
    }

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
