package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.await
import de.tum.informatics.www1.artemis.native_app.core.common.defaultInternetWorkRequest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.toJavaDuration

/**
 * Plans the background work of all calendar widgets together.
 */
internal class CalendarWidgetScheduler(
    private val context: Context,
    private val workManager: () -> WorkManager = { WorkManager.getInstance(context) }
) {

    companion object {
        val REFRESH_INTERVAL = 12.hours

        const val PERIODIC_REFRESH = "calendar_widget_periodic_refresh"
        const val REFRESH = "calendar_widget_refresh"
        const val REDRAW = "calendar_widget_redraw"
    }

    fun startPeriodicRefresh() {
        val request = PeriodicWorkRequestBuilder<RefreshCalendarWidgetWorker>(REFRESH_INTERVAL.toJavaDuration())
            .setConstraints(Constraints(requiredNetworkType = NetworkType.CONNECTED))
            .build()
        workManager().enqueueUniquePeriodicWork(PERIODIC_REFRESH, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun refreshNow() {
        workManager().enqueueUniqueWork(
            REFRESH,
            ExistingWorkPolicy.REPLACE,
            defaultInternetWorkRequest<RefreshCalendarWidgetWorker>(Data.EMPTY)
        )
    }

    /**
     * Replaces the planned redraw. A running redraw calls this as its last step, so replacing it loses nothing.
     */
    fun redrawIn(delay: Duration) {
        val request = OneTimeWorkRequestBuilder<RedrawCalendarWidgetWorker>()
            .setInitialDelay(delay.toJavaDuration())
            .build()
        workManager().enqueueUniqueWork(REDRAW, ExistingWorkPolicy.REPLACE, request)
    }

    suspend fun cancelRefresh() {
        workManager().cancelUniqueWork(REFRESH).await()
    }

    fun cancelAll() {
        listOf(PERIODIC_REFRESH, REFRESH, REDRAW).forEach { workManager().cancelUniqueWork(it) }
    }
}
