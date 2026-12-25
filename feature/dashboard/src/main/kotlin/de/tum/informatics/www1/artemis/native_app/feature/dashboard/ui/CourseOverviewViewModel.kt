package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.core.ui.ReloadableViewModel
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.util.CourseUtil
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardStorageService
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * View model that fetches the dashboard from the model and supports reloading of the dashboard.
 */
internal class CourseOverviewViewModel(
    private val dashboardService: DashboardService,
    private val dashboardStorageService: DashboardStorageService,
    private val serverConfigurationService: ServerConfigurationService,
    private val networkStatusProvider: NetworkStatusProvider,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ReloadableViewModel() {

    /**
     * Emit a unit to this flow, to reload the dashboard.
     */
    private val courseAccess = MutableSharedFlow<Long>(extraBufferCapacity = 1)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query
    val sorting = MutableStateFlow(CourseSorting.ALPHABETICAL_ASCENDING)

    private val _dashboardState = MutableStateFlow<DataState<Dashboard>>(DataState.Loading())
    val dashboard: StateFlow<DataState<Dashboard>> = combine(_dashboardState, query, sorting) { dashboardState, query, sorting ->
        if (dashboardState is DataState.Success) {
            val originalDashboard = dashboardState.data
            val searchTerm = query.trim()

            val filteredCourses = originalDashboard.courses.filter {
                it.course.title.contains(searchTerm, ignoreCase = true)
            }.toMutableList()
            val filteredRecentCourses = originalDashboard.recentCourses.filter {
                it.course.title.contains(searchTerm, ignoreCase = true)
            }.toMutableList()

            // The recent courses keep their order, the last opened one comes first.
            DataState.Success(Dashboard(courses = sortCourses(filteredCourses, sorting), recentCourses = filteredRecentCourses))
        } else {
            dashboardState
        }
    }.stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, DataState.Loading())

    private val _isRefreshing = MutableStateFlow(true)

    /**
     * True while the dashboard is loaded, also when the previously loaded one is still shown.
     */
    val isRefreshing: StateFlow<Boolean> = _isRefreshing

    private val _refreshFailed = Channel<Unit>(Channel.CONFLATED)

    /**
     * Emits when a refresh failed and the previously loaded dashboard is still shown.
     */
    val refreshFailed: Flow<Unit> = _refreshFailed.receiveAsFlow()

    private var loadJob: Job? = null

    /**
     * Load the dashboard on init and whenever the reloadDashboard flow emits a value.
     * Trigger a reordering of the courses when a course is accessed.
     */
    init {
        viewModelScope.launch(coroutineContext) {
            courseAccess.collect {
                val serverUrl = serverConfigurationService.serverUrl.first()

                // Starts over with the newer dashboard if a refresh finishes in the meantime.
                _dashboardState.update { currentState ->
                    currentState.bind { extractCoursesInSections(serverUrl, it) }
                }
            }
        }

        viewModelScope.launch(coroutineContext) {
            requestReload.collect {
                loadDashboard(coroutineContext)
            }
        }

        loadDashboard(coroutineContext)
    }

    /**
     * Always emits the latest dashboard. Automatically updated when [requestReload] is requested,
     * the login status changes or the server is updated.
     * A dashboard that is already loaded stays until a newer one has arrived.
     */
    private fun loadDashboard(context: CoroutineContext) {
        // The answer to an older request must not replace a newer one.
        loadJob?.cancel()
        loadJob = viewModelScope.launch(context) {
            var isFailureReported = false
            discardFailureReport()
            val serverUrl = serverConfigurationService.serverUrl.first()

            retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                dashboardService.loadDashboard().bind { dashboard ->
                    extractCoursesInSections(serverUrl, dashboard)
                }
            }.collect { dashboardState ->
                _isRefreshing.value = dashboardState is DataState.Loading

                if (dashboardState is DataState.Success || _dashboardState.value !is DataState.Success) {
                    _dashboardState.value = dashboardState
                    discardFailureReport()
                } else if (dashboardState is DataState.Failure && !isFailureReported) {
                    // The request is repeated whenever the connectivity changes, but reported only once.
                    isFailureReported = true
                    _refreshFailed.trySend(Unit)
                }
            }
        }
    }

    /**
     * The report waits while another screen is open, and may be outdated by then.
     */
    private fun discardFailureReport() {
        _refreshFailed.tryReceive()
    }

    fun onUpdateQuery(newQuery: String) {
        _query.value = newQuery
    }

    fun onUpdateSorting(newSorting: CourseSorting) {
        sorting.value = newSorting
    }

    suspend fun onCourseAccessed(courseId: Long) {
        val serverUrl = serverConfigurationService.serverUrl.first()
        dashboardStorageService.onCourseAccessed(
            courseId = courseId,
            serverHost = serverUrl
        )
        courseAccess.tryEmit(courseId)
    }

    /**
     * Moves the recently accessed courses to their own section, starting with the last opened one.
     */
    private suspend fun extractCoursesInSections(
        serverUrl: String,
        currentDashboard: Dashboard
    ): Dashboard {
        val allCourses = currentDashboard.courses + currentDashboard.recentCourses
        if (allCourses.size <= 5) {
            return currentDashboard
        }

        val lastAccessedCourses = dashboardStorageService.getLastAccesssedCourses(serverUrl).first()
        val (recentCourses, otherCourses) = allCourses.partition { lastAccessedCourses.containsKey(it.course.id) }

        return Dashboard(
            courses = otherCourses.toMutableList(),
            recentCourses = recentCourses
                .sortedByDescending { lastAccessedCourses[it.course.id] }
                .toMutableList()
        )
    }

    private fun sortCourses(
        courses: List<CourseWithScore>,
        sorting: CourseSorting
    ): MutableList<CourseWithScore> {
        val byTitle = compareBy(CourseUtil.createTitleComparator(), CourseWithScore::course)
        return when (sorting) {
            CourseSorting.ALPHABETICAL_ASCENDING -> courses.sortedWith(byTitle)
            CourseSorting.ALPHABETICAL_DESCENDING -> courses.sortedWith(byTitle.reversed())
        }.toMutableList()
    }
}

enum class CourseSorting {
    ALPHABETICAL_ASCENDING,
    ALPHABETICAL_DESCENDING,
}