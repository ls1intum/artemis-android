package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.share_picker

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertIs

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class SharePickerCoursesViewModelTest {

    private val authentication = MutableStateFlow<AccountService.AuthenticationData>(
        AccountService.AuthenticationData.LoggedIn("token", "user")
    )

    private val accountService = object : AccountService {
        override val authenticationData: Flow<AccountService.AuthenticationData> = authentication
        override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = Unit
        override suspend fun logout() = Unit
    }

    private val serverConfigurationService = object : ServerConfigurationService {
        override val serverUrl: Flow<String> = flowOf("https://artemis.example/")
        override suspend fun updateServerUrl(serverUrl: String) = Unit
    }

    private var responses = mutableListOf<NetworkResponse<Dashboard>>()

    private var loads = 0

    private val dashboardService = object : DashboardService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()
        override suspend fun loadDashboard(): NetworkResponse<Dashboard> {
            loads += 1
            return responses.removeAt(0)
        }
    }

    private val networkStatusProvider = object : NetworkStatusProvider {
        override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
            flowOf(NetworkStatusProvider.NetworkStatus.Internet)
    }

    private var viewModel: SharePickerCoursesViewModel? = null

    @After
    fun tearDown() {
        viewModel?.viewModelScope?.cancel()
        Dispatchers.resetMain()
    }

    private fun course(id: Long, title: String) = CourseWithScore(
        Course(id = id, title = title),
        CourseWithScore.TotalScores(0f, 0f, CourseWithScore.TotalScores.StudentScores(0f, 0f, 0f, 0f))
    )

    private fun TestScope.open(): SharePickerCoursesViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return SharePickerCoursesViewModel(dashboardService, accountService, serverConfigurationService, networkStatusProvider)
            .also { viewModel = it }
    }

    @Test
    fun `the courses of the dashboard are listed by title`() = runTest {
        val recent = course(3, "Recent")
        responses += NetworkResponse.Response(
            Dashboard(recentCourses = mutableListOf(recent), courses = mutableListOf(course(2, "beta"), course(1, "Alpha"), recent))
        )

        val viewModel = open()
        runCurrent()

        assertEquals(
            listOf("Alpha", "beta", "Recent"),
            (viewModel.courses.value as DataState.Success).data.map { it.course.title }
        )
    }

    @Test
    fun `another login loads the courses again and a logout shows none`() = runTest {
        responses += NetworkResponse.Response(Dashboard(courses = mutableListOf(course(1, "Old"))))
        responses += NetworkResponse.Response(Dashboard(courses = mutableListOf(course(2, "New"))))
        val viewModel = open()
        runCurrent()

        authentication.value = AccountService.AuthenticationData.LoggedIn("new token", "user")
        runCurrent()
        assertEquals(listOf("New"), (viewModel.courses.value as DataState.Success).data.map { it.course.title })

        authentication.value = AccountService.AuthenticationData.NotLoggedIn
        runCurrent()
        assertIs<DataState.Loading<*>>(viewModel.courses.value)
        assertEquals(2, loads)
    }

    @Test
    fun `a failed load is retried on request`() = runTest {
        repeat(3) { responses += NetworkResponse.Failure(RuntimeException("offline")) }
        responses += NetworkResponse.Response(Dashboard(courses = mutableListOf(course(1, "Alpha"))))
        val viewModel = open()
        testScheduler.advanceUntilIdle()
        assertIs<DataState.Failure<*>>(viewModel.courses.value)

        viewModel.onRequestReload()
        testScheduler.advanceUntilIdle()

        assertEquals(listOf("Alpha"), (viewModel.courses.value as DataState.Success).data.map { it.course.title })
    }
}
