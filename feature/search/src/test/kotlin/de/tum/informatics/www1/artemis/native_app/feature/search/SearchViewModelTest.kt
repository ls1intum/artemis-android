package de.tum.informatics.www1.artemis.native_app.feature.search

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.search.model.DISPLAYABLE_TYPES
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchFilter
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultMetadata
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultType
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchScope
import de.tum.informatics.www1.artemis.native_app.feature.search.service.SearchService
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchConfiguration
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class SearchViewModelTest {

    private data class Call(
        val types: List<SearchResultType>?,
        val courseId: Long?,
        val searchTerm: String
    )

    private class FakeSearchService : SearchService {
        val calls = mutableListOf<Call>()
        var requestedLimit: Int? = null
        var response: NetworkResponse<List<SearchResultDto>> = NetworkResponse.Response(emptyList())

        override suspend fun search(
            types: List<SearchResultType>?,
            courseId: Long?,
            searchTerm: String,
            limit: Int
        ): NetworkResponse<List<SearchResultDto>> {
            calls += Call(types, courseId, searchTerm)
            requestedLimit = limit
            return response
        }
    }

    private val dispatcher = StandardTestDispatcher()
    private val service = FakeSearchService()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        defaultScope: SearchScope = SearchScope.Course,
        limitResults: Int? = null
    ) = SearchViewModel(
        configuration = SearchConfiguration(
            courseId = COURSE_ID,
            defaultScope = defaultScope,
            limitResults = limitResults
        ),
        searchService = service,
        coroutineContext = dispatcher
    )

    /** Starts the view model and lets the initial search of the recent items run. */
    private fun TestScope.startedViewModel(
        defaultScope: SearchScope = SearchScope.Course,
        limitResults: Int? = null
    ): SearchViewModel {
        val viewModel = createViewModel(defaultScope, limitResults)
        viewModel.start()
        runCurrent()
        return viewModel
    }

    @Test
    fun `nothing is requested before start`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        viewModel.onUpdateQuery("sorting")
        advanceTimeBy(10_000)
        runCurrent()

        assertTrue(service.calls.isEmpty())
    }

    @Test
    fun `start loads the recent items of the course at once`() = runTest(dispatcher) {
        val viewModel = startedViewModel()

        assertEquals(listOf(Call(DISPLAYABLE_TYPES, COURSE_ID, "")), service.calls)
        assertEquals(DataState.Success(emptyList<SearchResultDto>()), viewModel.results.value)
    }

    @Test
    fun `start is idempotent`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        viewModel.start()
        runCurrent()

        assertEquals(1, service.calls.size)
    }

    @Test
    fun `as many results as possible are requested`() = runTest(dispatcher) {
        startedViewModel()

        assertEquals(25, service.requestedLimit)
    }

    @Test
    fun `one or two characters are reported as too short`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        assertFalse(viewModel.isSearchTermTooShort.value)

        viewModel.onUpdateQuery("ab ")
        runCurrent()
        assertTrue(viewModel.isSearchTermTooShort.value)

        viewModel.onUpdateQuery("abc")
        runCurrent()
        assertFalse(viewModel.isSearchTermTooShort.value)
    }

    @Test
    fun `spaces around the term are not searched for`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        viewModel.onUpdateQuery(" sorting ")
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals("sorting", service.calls.last().searchTerm)
    }

    @Test
    fun `one or two characters do not search`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        viewModel.onUpdateQuery("a")
        advanceTimeBy(1_000)
        viewModel.onUpdateQuery("ab")
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(1, service.calls.size)
    }

    @Test
    fun `three characters search 350 ms after the last change`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        viewModel.onUpdateQuery("abc")
        advanceTimeBy(SearchViewModel.DEBOUNCE_MILLIS - 1)
        runCurrent()
        assertEquals(1, service.calls.size)

        advanceTimeBy(1)
        runCurrent()
        assertEquals(Call(DISPLAYABLE_TYPES, COURSE_ID, "abc"), service.calls.last())
    }

    @Test
    fun `rapid typing sends one request`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        viewModel.onUpdateQuery("sor")
        advanceTimeBy(100)
        viewModel.onUpdateQuery("sort")
        advanceTimeBy(100)
        viewModel.onUpdateQuery("sorti")
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(listOf(Call(DISPLAYABLE_TYPES, COURSE_ID, ""), Call(DISPLAYABLE_TYPES, COURSE_ID, "sorti")), service.calls)
    }

    @Test
    fun `the all courses scope searches without a course`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        viewModel.onUpdateScope(SearchScope.Global)
        advanceTimeBy(1_000)
        runCurrent()

        assertNull(service.calls.last().courseId)
    }

    @Test
    fun `a filter restricts the types`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        viewModel.onSelectFilter(SearchFilter.Lectures)
        advanceTimeBy(1_000)
        runCurrent()

        assertEquals(listOf(SearchResultType.Lecture, SearchResultType.LectureUnit), service.calls.last().types)
    }

    @Test
    fun `the result limit truncates the results`() = runTest(dispatcher) {
        service.response = NetworkResponse.Response(
            List(5) { index -> SearchResultDto(id = index.toString(), type = "exercise") }
        )
        val viewModel = startedViewModel(defaultScope = SearchScope.Global, limitResults = 3)

        assertNull(service.calls.single().courseId)
        val results = viewModel.results.value as DataState.Success
        assertEquals(listOf("0", "1", "2"), results.data.map { it.id })
    }

    @Test
    fun `results the app cannot open neither show nor count for the limit`() = runTest(dispatcher) {
        service.response = NetworkResponse.Response(
            listOf(
                SearchResultDto(id = "0", type = "course"),
                SearchResultDto(id = "1", type = "exam"),
                SearchResultDto(id = "2", type = "exercise", metadata = SearchResultMetadata(courseId = 1, examId = 5)),
                SearchResultDto(id = "3", type = "post"),
                SearchResultDto(id = "4", type = "exercise"),
                SearchResultDto(id = "5", type = "channel")
            )
        )
        val viewModel = startedViewModel(defaultScope = SearchScope.Global, limitResults = 3)

        val results = viewModel.results.value as DataState.Success
        assertEquals(listOf("4", "5"), results.data.map { it.id })
    }

    @Test
    fun `a failure can be retried`() = runTest(dispatcher) {
        service.response = NetworkResponse.Failure(IOException("offline"))
        val viewModel = startedViewModel()
        assertTrue(viewModel.results.value is DataState.Failure)

        service.response = NetworkResponse.Response(emptyList())
        viewModel.onRequestReload()
        runCurrent()

        assertEquals(2, service.calls.size)
        assertTrue(viewModel.results.value is DataState.Success)
    }

    @Test
    fun `a retry after shortening the term does not repeat the old search`() = runTest(dispatcher) {
        val viewModel = startedViewModel()
        service.response = NetworkResponse.Failure(IOException("offline"))
        viewModel.onUpdateQuery("sorting")
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, service.calls.size)

        viewModel.onUpdateQuery("so")
        advanceTimeBy(1_000)
        viewModel.onRequestReload()
        runCurrent()

        assertEquals(2, service.calls.size)
    }

    private companion object {
        const val COURSE_ID = 42L
    }
}
