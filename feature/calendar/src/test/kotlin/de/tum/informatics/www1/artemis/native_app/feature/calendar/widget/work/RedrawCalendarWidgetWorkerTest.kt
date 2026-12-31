package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.WorkManagerTestInitHelper
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgets
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.Executors
import kotlin.test.assertEquals
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class RedrawCalendarWidgetWorkerTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scheduler = CalendarWidgetScheduler(context)
    private val executor = Executors.newFixedThreadPool(2)

    /**
     * Plans the next redraw as its last step, like the real widgets.
     */
    private val widgets = object : CalendarWidgets {
        override fun installedIds(): List<Int> = listOf(1)

        override suspend fun redrawAll() = scheduler.redrawIn(5.hours)
    }

    private val workerFactory = object : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters
        ): ListenableWorker = RedrawCalendarWidgetWorker(appContext, workerParameters, widgets)
    }

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(
            context,
            Configuration.Builder().setWorkerFactory(workerFactory).setExecutor(executor).build(),
            WorkManagerTestInitHelper.ExecutorsMode.PRESERVE_EXECUTORS
        )
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
        executor.shutdown()
    }

    private fun planned(): WorkInfo? = WorkManager.getInstance(context)
        .getWorkInfosForUniqueWork(CalendarWidgetScheduler.REDRAW).get()
        .singleOrNull { it.initialDelayMillis > 0 }

    @Test
    fun `a running redraw leaves the next one planned`() = runBlocking {
        scheduler.redrawIn(Duration.ZERO)

        val next = withTimeout(30.seconds) {
            while (planned() == null) {
                // WorkManager starts its workers on the main thread, which is the thread of this test.
                shadowOf(Looper.getMainLooper()).idle()
                delay(20.milliseconds)
            }
            planned()
        }

        assertEquals(WorkInfo.State.ENQUEUED, next?.state)
        assertEquals(5.hours.inWholeMilliseconds, next?.initialDelayMillis)
    }
}
