package de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetSelection
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetStore
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgets
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Lets the user choose the course of the widget with the id [widgetId].
 */
class CalendarWidgetConfigurationViewModel internal constructor(
    private val widgetId: Int,
    private val sessionGate: SessionGate,
    private val artemisContextProvider: ArtemisContextProvider,
    private val dashboardService: DashboardService,
    private val store: CalendarWidgetStore,
    private val widgets: CalendarWidgets,
    private val scheduler: CalendarWidgetScheduler,
    coroutineScope: CoroutineScope? = null
) : ViewModel() {

    sealed interface State {
        data object Loading : State
        data object SignedOut : State
        data object Failed : State

        /**
         * @param token the session the courses were loaded for.
         */
        data class Courses(val token: SessionToken, val courses: List<Course>) : State

        /**
         * The course is stored, the screen can be closed.
         */
        data object Saved : State
    }

    private val scope = coroutineScope ?: viewModelScope

    private val _state = MutableStateFlow<State>(State.Loading)
    val state: StateFlow<State> = _state.asStateFlow()

    private var loadJob: Job? = null

    init {
        scope.launch {
            // Continues on its own once the user has signed in and returned.
            sessionGate.sessions.map { it?.token }.distinctUntilChanged().collect(::load)
        }
    }

    fun retry() = load(sessionGate.currentSnapshot()?.token)

    /**
     * The user may have enrolled in a course or got a connection meanwhile.
     */
    fun onReturn() {
        val current = state.value
        if (current == State.Failed || (current is State.Courses && current.courses.isEmpty())) retry()
    }

    fun choose(token: SessionToken, course: Course) {
        val courseId = course.id ?: return
        scope.launch {
            val selection = CalendarWidgetSelection(
                courseId = courseId,
                courseTitle = course.title,
                serverUrl = token.serverUrl,
                loginName = token.loginName,
                revision = UUID.randomUUID().toString()
            )
            // If the session has ended meanwhile, the state follows from the new one.
            sessionGate.commitIfCurrent(token) { store.select(widgetId, selection) } ?: return@launch

            scheduler.startPeriodicRefresh()
            scheduler.refreshNow()
            widgets.redrawAll()
            _state.value = State.Saved
        }
    }

    private fun load(token: SessionToken?) {
        loadJob?.cancel()
        if (token == null) {
            _state.value = State.SignedOut
            return
        }

        _state.value = State.Loading
        loadJob = scope.launch {
            // The service uses the account of this context, which follows the session with a delay.
            artemisContextProvider.stateFlow.filterIsInstance<ArtemisContext.LoggedIn>()
                .first { it.serverUrl == token.serverUrl && it.loginName == token.loginName }

            _state.value = when (val response = dashboardService.loadDashboard()) {
                is NetworkResponse.Response -> State.Courses(token, response.data.courses.map { it.course })
                is NetworkResponse.Failure -> State.Failed
            }
        }
    }
}
