package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Loads the events of all widgets.
 */
internal class RefreshCalendarWidgetWorker(
    appContext: Context,
    params: WorkerParameters,
    private val refresher: CalendarWidgetRefresher
) : CoroutineWorker(appContext, params) {

    private companion object {
        const val MAX_ATTEMPTS = 5
    }

    override suspend fun doWork(): Result = when (refresher.refresh()) {
        CalendarWidgetRefresher.Outcome.DONE -> Result.success()
        // The next periodic work tries again anyway.
        CalendarWidgetRefresher.Outcome.RETRY ->
            if (runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry() else Result.failure()
    }
}
