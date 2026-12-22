package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.share_picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The courses of the dashboard for the first step of the share picker, by title. Another login or server loads them
 * again, a logout shows none.
 */
class SharePickerCoursesViewModel(
    private val dashboardService: DashboardService,
    private val accountService: AccountService,
    private val serverConfigurationService: ServerConfigurationService,
    private val networkStatusProvider: NetworkStatusProvider,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val reload = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    @OptIn(ExperimentalCoroutinesApi::class)
    val courses: StateFlow<DataState<List<CourseWithScore>>> =
        combine(
            accountService.authenticationData,
            serverConfigurationService.serverUrl,
            reload.onStart { emit(Unit) }
        ) { authentication, _, _ -> authentication is AccountService.AuthenticationData.LoggedIn }
            .flatMapLatest { isLoggedIn ->
                if (!isLoggedIn) {
                    flowOf(DataState.Loading())
                } else {
                    retryOnInternet(networkStatusProvider.currentNetworkStatus) { dashboardService.loadDashboard() }
                        .map { state ->
                            state.bind { dashboard -> dashboard.courses.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.course.title }) }
                        }
                }
            }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, DataState.Loading())

    fun onRequestReload() {
        reload.tryEmit(Unit)
    }
}
