package de.tum.informatics.www1.artemis.native_app.feature.search.service.impl

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultType
import de.tum.informatics.www1.artemis.native_app.feature.search.service.SearchService
import io.ktor.client.request.parameter
import io.ktor.http.appendPathSegments

class SearchServiceImpl(
    ktorProvider: KtorProvider,
    artemisContextProvider: ArtemisContextProvider
) : LoggedInBasedServiceImpl(ktorProvider, artemisContextProvider), SearchService {

    override suspend fun search(
        types: List<SearchResultType>?,
        courseId: Long?,
        searchTerm: String,
        limit: Int
    ): NetworkResponse<List<SearchResultDto>> {
        return getRequest {
            url {
                appendPathSegments(*Api.Search.path)
            }
            parameter("q", searchTerm)
            parameter("limit", limit)
            // Artemis 9.9 knows only the single courseId, its successor courseIds came with 10.0.
            // Switch to courseIds once the minimum server version is 10.0 or later.
            if (courseId != null) {
                parameter("courseId", courseId)
            }
            if (types != null) {
                parameter("types", types.joinToString(",") { it.apiType })
            }
        }
    }
}
