package de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.calendar.configuration.CalendarWidgetConfigurationViewModel.State
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetState
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.CalendarWidgetStore
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.FakeWidgets
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.InMemoryPreferences
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.selection
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetConfigurationViewModelTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val course = Course(id = 3, title = "Ipsum")
    private val store = CalendarWidgetStore(InMemoryPreferences())
    private val widgets = FakeWidgets(listOf(1))

    private var response: NetworkResponse<Dashboard> = NetworkResponse.Response(
        Dashboard(
            courses = mutableListOf(
                CourseWithScore(
                    course,
                    CourseWithScore.TotalScores(0f, 0f, CourseWithScore.TotalScores.StudentScores(0f, 0f, 0f, 0f))
                )
            )
        )
    )

    private val dashboardService = object : DashboardService {
        override val onArtemisContextChanged: Flow<Nothing> = emptyFlow()

        override suspend fun loadDashboard(): NetworkResponse<Dashboard> = response
    }

    private val artemisContext = MutableStateFlow<ArtemisContext>(
        ArtemisContextImpl.LoggedIn("https://artemis.example/", "user", "user")
    )

    private val contextProvider = object : ArtemisContextProvider {
        override val stateFlow: StateFlow<ArtemisContext> = artemisContext

        override fun setCourseId(courseId: Long) = Unit

        override fun clearCourseId() = Unit
    }

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().build())
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    private fun viewModel(gate: TestSessionGate, scope: CoroutineScope) = CalendarWidgetConfigurationViewModel(
        1, gate.gate, contextProvider, dashboardService, store, widgets, CalendarWidgetScheduler(context), scope
    )

    private suspend fun state() = store.states(listOf(1)).getValue(1)

    @Test
    fun `the courses appear once the user has signed in`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope)
        val viewModel = viewModel(gate, backgroundScope)
        assertEquals(State.SignedOut, viewModel.state.value)

        val token = gate.login().token

        assertEquals(State.Courses(token, listOf(course)), viewModel.state.value)
    }

    @Test
    fun `a chosen course is stored, drawn and loaded`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope)
        val token = gate.login().token
        val viewModel = viewModel(gate, backgroundScope)

        viewModel.choose(token, course)

        assertEquals(State.Saved, viewModel.state.value)
        assertEquals(selection(token), state().selection?.copy(revision = "a"))
        assertEquals(1, widgets.redrawCount)
        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork(CalendarWidgetScheduler.REFRESH).get()
        assertTrue(work.single().state == WorkInfo.State.ENQUEUED)
    }

    @Test
    fun `a course of an ended session is not stored`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope)
        val token = gate.login().token
        val viewModel = viewModel(gate, backgroundScope)

        gate.logout()
        viewModel.choose(token, course)

        assertEquals(State.SignedOut, viewModel.state.value)
        assertEquals(CalendarWidgetState(), state())
    }

    @Test
    fun `the courses are not loaded with the previous account`() = runTest(UnconfinedTestDispatcher()) {
        artemisContext.value = ArtemisContextImpl.LoggedIn("https://artemis.example/", "other", "other")
        val gate = TestSessionGate(backgroundScope)
        val token = gate.login().token
        val viewModel = viewModel(gate, backgroundScope)
        assertEquals(State.Loading, viewModel.state.value)

        artemisContext.value = ArtemisContextImpl.LoggedIn("https://artemis.example/", "user", "user")

        assertEquals(State.Courses(token, listOf(course)), viewModel.state.value)
    }

    @Test
    fun `an empty list is loaded again on return`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope)
        val token = gate.login().token
        val withCourse = response
        response = NetworkResponse.Response(Dashboard())
        val viewModel = viewModel(gate, backgroundScope)
        assertEquals(State.Courses(token, emptyList()), viewModel.state.value)

        response = withCourse
        viewModel.onReturn()

        assertEquals(State.Courses(token, listOf(course)), viewModel.state.value)
    }

    @Test
    fun `a failure can be tried again`() = runTest(UnconfinedTestDispatcher()) {
        val gate = TestSessionGate(backgroundScope)
        val token = gate.login().token
        val success = response
        response = NetworkResponse.Failure(IOException())
        val viewModel = viewModel(gate, backgroundScope)
        assertEquals(State.Failed, viewModel.state.value)

        response = success
        viewModel.retry()

        assertEquals(State.Courses(token, listOf(course)), viewModel.state.value)
    }
}
