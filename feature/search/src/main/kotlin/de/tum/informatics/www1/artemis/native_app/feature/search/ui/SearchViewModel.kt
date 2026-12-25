package de.tum.informatics.www1.artemis.native_app.feature.search.ui

import kotlinx.coroutines.plus
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import de.tum.informatics.www1.artemis.native_app.feature.search.service.MAX_SEARCH_RESULTS
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.search.model.DISPLAYABLE_TYPES
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchFilter
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchScope
import de.tum.informatics.www1.artemis.native_app.feature.search.service.SearchService
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * @param courseId the course searched in [SearchScope.Course]; null where there is no course, as on the dashboard
 * @param limitResults the number of results to keep at most, or null to keep all the server returns
 */
data class SearchConfiguration(
    val courseId: Long?,
    val defaultScope: SearchScope,
    val limitResults: Int? = null
)

/**
 * Searches as the user types: 350 ms after the last change of the term, the scope or the filter.
 * An empty term loads the recent items, a term of one or two characters does not search.
 * Nothing is requested before [start] is called, so that the search runs only once it is shown.
 */
@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val configuration: SearchConfiguration,
    private val searchService: SearchService,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _scope = MutableStateFlow(configuration.defaultScope)
    val scope: StateFlow<SearchScope> = _scope.asStateFlow()

    private val _selectedFilter = MutableStateFlow<SearchFilter?>(null)
    val selectedFilter: StateFlow<SearchFilter?> = _selectedFilter.asStateFlow()

    private val _results = MutableStateFlow<DataState<List<SearchResultDto>>>(DataState.Loading())
    val results: StateFlow<DataState<List<SearchResultDto>>> = _results.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    /**
     * Whether the term has one or two characters, for which nothing is searched and the results do not match
     */
    val isSearchTermTooShort: StateFlow<Boolean> = _query
        .map { it.trim().length in 1 until MIN_SEARCH_TERM_LENGTH }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    private val reload = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private var isStarted = false

    fun start() {
        if (isStarted) return
        isStarted = true

        var isFirstRequest = true
        val requests = combine(_query, _scope, _selectedFilter) { query, scope, filter ->
            SearchRequest(
                searchTerm = query.trim(),
                courseId = if (scope == SearchScope.Course) configuration.courseId else null,
                filter = filter
            )
        }
            .distinctUntilChanged()
            .debounce {
                // The recent items are loaded at once when the search is shown.
                if (isFirstRequest) {
                    isFirstRequest = false
                    0L
                } else {
                    DEBOUNCE_MILLIS
                }
            }

        viewModelScope.launch(coroutineContext) {
            requests
                // Every change replaces the reload subscription, so a retry repeats the current request.
                .flatMapLatest { request -> reload.onStart { emit(Unit) }.map { request } }
                // Checked after the reload, so that a retry with a too short term does not search either.
                .filter { it.searchTerm.isEmpty() || it.searchTerm.length >= MIN_SEARCH_TERM_LENGTH }
                .collectLatest { request -> performSearch(request) }
        }
    }

    fun onUpdateQuery(query: String) {
        _query.value = query
    }

    fun onUpdateScope(scope: SearchScope) {
        _scope.value = scope
    }

    fun onSelectFilter(filter: SearchFilter?) {
        _selectedFilter.value = filter
    }

    fun onRequestReload() {
        reload.tryEmit(Unit)
    }

    private suspend fun performSearch(request: SearchRequest) {
        _isLoading.value = true
        try {
            val response = searchService.search(
                types = request.filter?.apiTypes ?: DISPLAYABLE_TYPES,
                courseId = request.courseId,
                searchTerm = request.searchTerm,
                // Some of them cannot be opened in the app, e.g. the exercises of an exam, and must not take the place of the others
                limit = MAX_SEARCH_RESULTS
            )
            _results.value = when (response) {
                is NetworkResponse.Response -> {
                    val limit = configuration.limitResults
                    // Only what the app can open is shown, like the iOS app, so nothing else may count for the limit.
                    val displayable = response.data.filter { it.isDisplayable }
                    DataState.Success(if (limit != null) displayable.take(limit) else displayable)
                }
                is NetworkResponse.Failure -> DataState.Failure(response.exception)
            }
        } finally {
            _isLoading.value = false
        }
    }

    private data class SearchRequest(
        val searchTerm: String,
        val courseId: Long?,
        val filter: SearchFilter?
    )

    companion object {
        const val DEBOUNCE_MILLIS = 350L
        const val MIN_SEARCH_TERM_LENGTH = 3
    }
}
