package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardStorageService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseOverviewViewModelTest {

    private val failure = NetworkResponse.Failure<Dashboard>(IOException("offline"))
    private val networkStatus =
        MutableStateFlow<NetworkStatusProvider.NetworkStatus>(NetworkStatusProvider.NetworkStatus.Internet)
    private val lastAccessedCourses = MutableStateFlow(emptyMap<Long, Long>())

    private var storageRead: CompletableDeferred<Unit>? = null
    private var loadDashboard: suspend () -> NetworkResponse<Dashboard> = { failure }

    @Test
    fun `courses are sorted regardless of case, umlauts and the number of digits`() = runTest {
        val sorted = listOf("Alpha 2", "Alpha 10", "beta", "Ökonomie", "Physics", "zeta")
        loadDashboard = { dashboard(*sorted.shuffled().toTypedArray()) }
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertEquals(sorted, viewModel.shownDashboard.courses.titles)

        viewModel.onUpdateSorting(CourseSorting.ALPHABETICAL_DESCENDING)
        advanceUntilIdle()

        assertEquals(sorted.reversed(), viewModel.shownDashboard.courses.titles)
    }

    @Test
    fun `recently accessed courses start with the last opened one`() = runTest {
        lastAccessedCourses.value = mapOf(1L to 10L, 2L to 30L, 3L to 20L)
        loadDashboard = { dashboard("A", "B", "C", "D", "E", "F") }
        val viewModel = createViewModel()
        advanceUntilIdle()
        assertEquals(listOf("B", "C", "A"), viewModel.shownDashboard.recentCourses.titles)

        viewModel.onUpdateSorting(CourseSorting.ALPHABETICAL_DESCENDING)
        viewModel.onCourseAccessed(1L)
        advanceUntilIdle()
        assertEquals(listOf("A", "B", "C"), viewModel.shownDashboard.recentCourses.titles)
        assertEquals(listOf("F", "E", "D"), viewModel.shownDashboard.courses.titles)

        viewModel.onCourseAccessed(4L)
        advanceUntilIdle()
        assertEquals(listOf("D", "A", "B"), viewModel.shownDashboard.recentCourses.titles)
        assertEquals(listOf("F", "E", "C"), viewModel.shownDashboard.courses.titles)
    }

    @Test
    fun `a failed refresh keeps the courses and is reported once`() = runTest {
        loadDashboard = { dashboard("A") }
        val viewModel = createViewModel()
        advanceUntilIdle()
        var reports = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.refreshFailed.collect { reports++ }
        }

        loadDashboard = { failure }
        viewModel.onRequestReload()
        assertTrue(viewModel.isRefreshing.value)
        assertEquals(listOf("A"), viewModel.shownDashboard.courses.titles)
        advanceUntilIdle()

        assertFalse(viewModel.isRefreshing.value)
        assertEquals(listOf("A"), viewModel.shownDashboard.courses.titles)
        assertEquals(1, reports)

        networkStatus.value = NetworkStatusProvider.NetworkStatus.Unavailable
        advanceUntilIdle()
        assertEquals(1, reports)

        loadDashboard = { dashboard("A", "B") }
        networkStatus.value = NetworkStatusProvider.NetworkStatus.Internet
        advanceUntilIdle()
        assertEquals(listOf("A", "B"), viewModel.shownDashboard.courses.titles)
        assertEquals(1, reports)
    }

    @Test
    fun `a failed first load is shown as failure`() = runTest {
        val viewModel = createViewModel()
        advanceUntilIdle()

        assertTrue(viewModel.dashboard.value is DataState.Failure)
        assertFalse(viewModel.isRefreshing.value)
    }

    @Test
    fun `a late answer does not replace a newer one`() = runTest {
        val lateAnswer = CompletableDeferred<NetworkResponse<Dashboard>>()
        loadDashboard = { lateAnswer.await() }
        val viewModel = createViewModel()
        loadDashboard = { dashboard("New") }
        viewModel.onRequestReload()
        advanceUntilIdle()

        lateAnswer.complete(dashboard("Old"))
        advanceUntilIdle()

        assertEquals(listOf("New"), viewModel.shownDashboard.courses.titles)
    }

    @Test
    fun `opening a course does not replace a newer dashboard with the old one`() = runTest {
        loadDashboard = { dashboard("A", "B", "C", "D", "E", "F") }
        val viewModel = createViewModel()
        advanceUntilIdle()

        val slowRead = CompletableDeferred<Unit>()
        storageRead = slowRead
        viewModel.onCourseAccessed(1L)
        storageRead = null
        loadDashboard = { dashboard("A", "B", "C", "D", "E", "F", "New") }
        viewModel.onRequestReload()
        advanceUntilIdle()
        slowRead.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("A"), viewModel.shownDashboard.recentCourses.titles)
        assertEquals(listOf("B", "C", "D", "E", "F", "New"), viewModel.shownDashboard.courses.titles)
    }

    @Test
    fun `a failure is not reported any more once the courses are up to date`() = runTest {
        loadDashboard = { dashboard("A") }
        val viewModel = createViewModel()
        advanceUntilIdle()
        loadDashboard = { failure }
        viewModel.onRequestReload()
        advanceUntilIdle()

        loadDashboard = { dashboard("A", "B") }
        networkStatus.value = NetworkStatusProvider.NetworkStatus.Unavailable
        advanceUntilIdle()

        var reports = 0
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.refreshFailed.collect { reports++ }
        }
        advanceUntilIdle()
        assertEquals(listOf("A", "B"), viewModel.shownDashboard.courses.titles)
        assertEquals(0, reports)
    }

    @Test
    fun `spaces around the search term are ignored`() = runTest {
        loadDashboard = { dashboard("Algebra", "Physics 1") }
        val viewModel = createViewModel()

        viewModel.onUpdateQuery(" ")
        advanceUntilIdle()
        assertEquals(listOf("Algebra", "Physics 1"), viewModel.shownDashboard.courses.titles)

        viewModel.onUpdateQuery(" algebra ")
        advanceUntilIdle()
        assertEquals(listOf("Algebra"), viewModel.shownDashboard.courses.titles)
    }

    private fun TestScope.createViewModel() = CourseOverviewViewModel(
        dashboardService = object : DashboardService {
            override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

            override suspend fun loadDashboard() = this@CourseOverviewViewModelTest.loadDashboard()
        },
        dashboardStorageService = object : DashboardStorageService {
            override suspend fun onCourseAccessed(serverHost: String, courseId: Long) {
                val accessed = lastAccessedCourses.value + (courseId to 100L + courseId)
                lastAccessedCourses.value = accessed.entries
                    .sortedByDescending { it.value }
                    .take(3)
                    .associate { it.toPair() }
            }

            override suspend fun getLastAccesssedCourses(serverHost: String): Flow<Map<Long, Long>> {
                storageRead?.await()
                return lastAccessedCourses
            }
        },
        serverConfigurationService = object : ServerConfigurationService {
            override val serverUrl: Flow<String> = flowOf("https://artemis.example")
            override suspend fun updateServerUrl(serverUrl: String) = Unit
        },
        networkStatusProvider = object : NetworkStatusProvider {
            override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> = networkStatus
        },
        coroutineContext = UnconfinedTestDispatcher(testScheduler)
    )

    private fun dashboard(vararg titles: String): NetworkResponse<Dashboard> = NetworkResponse.Response(
        Dashboard(
            courses = titles.mapIndexed { index, title ->
                courseWithScore(Course(id = index + 1L, title = title))
            }.toMutableList()
        )
    )

    private val CourseOverviewViewModel.shownDashboard: Dashboard
        get() = checkNotNull(dashboard.value.orNull())

    private val List<CourseWithScore>.titles: List<String>
        get() = map { it.course.title }
}
