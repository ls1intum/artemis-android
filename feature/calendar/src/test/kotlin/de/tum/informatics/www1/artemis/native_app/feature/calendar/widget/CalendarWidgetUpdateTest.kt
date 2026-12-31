package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.glance.action.actionParametersOf
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetUpdateTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = CalendarWidgetStore(InMemoryPreferences())
    private val widgets = FakeWidgets(listOf(1))
    private val scheduler = CalendarWidgetScheduler(context)

    @get:Rule
    val koin = KoinTestRule.create {
        modules(module {
            single { store }
            single<CalendarWidgets> { widgets }
            single { scheduler }
        })
    }

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    private fun isPlanned(name: String): Boolean =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get().isNotEmpty()

    @Test
    fun `there are no widgets on a device that does not support them`() = runBlocking {
        val withoutWidgets = object : ContextWrapper(context) {
            override fun getSystemService(name: String): Any? =
                if (name == Context.APPWIDGET_SERVICE) null else super.getSystemService(name)
        }
        assertNull(AppWidgetManager.getInstance(withoutWidgets))
        val widgets = CalendarWidgetsImpl(withoutWidgets, store, scheduler)

        assertEquals(emptyList(), widgets.installedIds())
        widgets.redrawAll()
        assertFalse(isPlanned(CalendarWidgetScheduler.REDRAW))
    }

    @Test
    fun `trying again shows that the events are loading before it loads them`() = runBlocking {
        val widgetId = 1
        val provider = AppWidgetProviderInfo().apply {
            provider = ComponentName(context, CalendarWidgetReceiver::class.java)
        }
        shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(widgetId, provider)
        val token = SessionToken("https://artemis.example/", "user", 1)
        store.select(widgetId, selection(token))
        store.setLoaded(widgetId, selection(token), token, LoadedEvents(NOW, listOf(DEADLINE)))

        widgets.onRedraw = {
            assertNull(store.states(listOf(widgetId)).getValue(widgetId).content)
            assertFalse(isPlanned(CalendarWidgetScheduler.REFRESH))
        }
        val glanceId = GlanceAppWidgetManager(context).getGlanceIdBy(widgetId)
        RetryCalendarWidgetAction().onAction(context, glanceId, actionParametersOf())

        assertEquals(1, widgets.redrawCount)
        assertTrue(isPlanned(CalendarWidgetScheduler.REFRESH))
    }

    @Test
    fun `the widgets are drawn again in a new time zone`() {
        CalendarWidgetReceiver().onReceive(context, Intent(Intent.ACTION_TIMEZONE_CHANGED))

        assertTrue(isPlanned(CalendarWidgetScheduler.REDRAW))
    }

    @Test
    fun `nothing is planned in a new time zone without a widget`() {
        widgets.ids = emptyList()

        CalendarWidgetReceiver().onReceive(context, Intent(Intent.ACTION_TIMEZONE_CHANGED))

        assertFalse(isPlanned(CalendarWidgetScheduler.REDRAW))
    }
}
