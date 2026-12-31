package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.glance.GlanceId
import androidx.glance.GlanceTheme
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Shows the next deadlines, the next lecture and the next tutorial of a course on the home screen. It only draws what
 * is stored and never loads anything itself.
 */
class CalendarWidget : GlanceAppWidget(), KoinComponent {

    private val store: CalendarWidgetStore by inject()
    private val sessionGate: SessionGate by inject()

    // The number of columns depends on the width.
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        // Until then the widget keeps what it showed before, instead of asking for a sign-in for a moment.
        sessionGate.awaitReady(SESSION_TIMEOUT)

        val uiStates = uiStates(
            // Draws the signed out state if the session is still not known.
            tokens = sessionGate.sessions.map { it?.token }.onStart { emit(sessionGate.currentSnapshot()?.token) },
            states = store.state(widgetId),
            times = minutes()
        )
        val initialUiState = uiStates.first()

        provideContent {
            // Glance does not start again for an update while this is still running, so it follows every change.
            val uiState by uiStates.collectAsState(initialUiState)
            GlanceTheme {
                CalendarWidgetView(widgetId, uiState)
            }
        }
    }

    override suspend fun onDelete(context: Context, glanceId: GlanceId) {
        store.delete(GlanceAppWidgetManager(context).getAppWidgetId(glanceId))
    }

    private fun minutes(): Flow<Instant> = flow {
        while (true) {
            emit(Clock.System.now())
            delay(1.minutes)
        }
    }

    internal companion object {
        private val SESSION_TIMEOUT = 5.seconds

        fun uiStates(
            tokens: Flow<SessionToken?>,
            states: Flow<CalendarWidgetState>,
            times: Flow<Instant>
        ): Flow<CalendarWidgetUiState> =
            combine(tokens, states, times, CalendarWidgetUiState::of).distinctUntilChanged()
    }
}
