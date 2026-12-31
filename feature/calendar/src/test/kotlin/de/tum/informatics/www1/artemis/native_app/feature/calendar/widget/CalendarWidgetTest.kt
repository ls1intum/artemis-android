package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.runComposition
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalGlanceApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun tearDown() {
        scope.cancel()
        stopKoin()
    }

    private fun texts(view: View): List<String> = when (view) {
        is TextView -> listOf(view.text.toString())
        is ViewGroup -> (0 until view.childCount).flatMap { texts(view.getChildAt(it)) }
        else -> emptyList()
    }

    @Test
    fun `a widget that is being drawn replaces the course when the session ends`() = runBlocking {
        val widgetId = 1
        shadowOf(AppWidgetManager.getInstance(context)).addBoundWidget(widgetId, AppWidgetProviderInfo())
        val store = CalendarWidgetStore(InMemoryPreferences())
        val gate = TestSessionGate(scope)
        val token = gate.login().token
        store.select(widgetId, selection(token))
        startKoin {
            modules(
                module {
                    single { store }
                    single<SessionGate> { gate.gate }
                }
            )
        }

        val shown = MutableStateFlow<RemoteViews?>(null)
        scope.launch {
            CalendarWidget().runComposition(
                context = context,
                id = GlanceAppWidgetManager(context).getGlanceIdBy(widgetId),
                sizes = listOf(DpSize(150.dp, 150.dp))
            ).collect { shown.value = it }
        }
        awaitText(shown) { "Ipsum" in it }

        gate.logout()

        awaitText(shown) { "Ipsum" !in it }
    }

    private suspend fun awaitText(shown: MutableStateFlow<RemoteViews?>, matches: (List<String>) -> Boolean) {
        withTimeout(30.seconds) {
            shown.first { views -> views != null && matches(texts(views.apply(context, FrameLayout(context)))) }
        }
    }
}
