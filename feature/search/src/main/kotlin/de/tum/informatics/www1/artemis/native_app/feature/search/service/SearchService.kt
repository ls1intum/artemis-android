package de.tum.informatics.www1.artemis.native_app.feature.search.service

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultType

interface SearchService {

    /**
     * Searches for [searchTerm]. An empty term returns recently changed items.
     *
     * @param types the types to return, or null for all types
     * @param courseId the course to search in, or null to search all courses the user can access
     */
    suspend fun search(
        types: List<SearchResultType>?,
        courseId: Long?,
        searchTerm: String
    ): NetworkResponse<List<SearchResultDto>>
}
