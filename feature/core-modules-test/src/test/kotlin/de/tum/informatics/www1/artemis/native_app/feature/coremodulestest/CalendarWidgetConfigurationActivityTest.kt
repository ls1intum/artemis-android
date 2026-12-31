package de.tum.informatics.www1.artemis.native_app.feature.coremodulestest

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.appModule
import de.tum.informatics.www1.artemis.native_app.android.ui.CalendarWidgetConfigurationActivity
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetConfigurationActivityTest {

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        // The manifest of the app is not part of this module, so the activity has no theme here.
        shadowOf(context.packageManager).addOrUpdateActivity(
            ActivityInfo().apply {
                packageName = context.packageName
                name = CalendarWidgetConfigurationActivity::class.java.name
                theme = androidx.appcompat.R.style.Theme_AppCompat_Light_NoActionBar
            }
        )
        startKoin {
            androidContext(context)
            modules(appModule)
        }
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    private fun launch(widgetId: Int): ActivityController<CalendarWidgetConfigurationActivity> {
        val intent = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        return Robolectric.buildActivity(CalendarWidgetConfigurationActivity::class.java, intent).setup()
    }

    private fun assertCancelled(activity: Activity, widgetId: Int) {
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
        assertEquals(widgetId, shadowOf(activity).resultIntent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
    }

    @Test
    fun `leaving without a course cancels adding the widget, also after a rotation`() {
        val controller = launch(widgetId = 5)
        assertCancelled(controller.get(), widgetId = 5)

        controller.recreate()

        assertFalse(controller.get().isFinishing)
        controller.get().onBackPressedDispatcher.onBackPressed()
        assertTrue(controller.get().isFinishing)
        assertCancelled(controller.get(), widgetId = 5)
    }

    @Test
    fun `without the id of a widget nothing is shown`() {
        val activity = Robolectric.buildActivity(CalendarWidgetConfigurationActivity::class.java, Intent()).create().get()

        assertTrue(activity.isFinishing)
        assertEquals(Activity.RESULT_CANCELED, shadowOf(activity).resultCode)
    }
}
