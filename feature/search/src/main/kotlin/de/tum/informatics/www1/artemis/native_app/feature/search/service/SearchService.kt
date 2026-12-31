package de.tum.informatics.www1.artemis.native_app.feature.search.service

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultType

/** The server does not return more results at once */
const val MAX_SEARCH_RESULTS = 25

interface SearchService {

    /**
     * Searches for [searchTerm]. An empty term returns recently changed items.
     *
     * @param types the types to return, or null for all types
     * @param courseId the course to search in, or null to search all courses the user can access
     * @param limit the number of results the server returns at most, up to [MAX_SEARCH_RESULTS]
     */
    suspend fun search(
        types: List<SearchResultType>?,
        courseId: Long?,
        searchTerm: String,
        limit: Int
    ): NetworkResponse<List<SearchResultDto>>
}
