package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgets

/**
 * Draws the widgets again when an event is over.
 */
internal class RedrawCalendarWidgetWorker(
    appContext: Context,
    params: WorkerParameters,
    private val widgets: CalendarWidgets
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        widgets.redrawAll()
        return Result.success()
    }
}
