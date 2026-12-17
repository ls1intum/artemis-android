package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist

import androidx.paging.PagingSource
import androidx.paging.PagingState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.util.ForwardedMessagesHandler
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.PostingType
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost


class MetisSearchPagingSource(
    private val metisService: MetisService,
    private val context: MetisService.StandalonePostsContext,
    private val authToken: String,
    private val serverUrl: String,
    private val pageSize: Int,
    private val forwardedMessagesHandler: ForwardedMessagesHandler
) : PagingSource<Int, StandalonePost>() {
    override fun getRefreshKey(state: PagingState<Int, StandalonePost>): Int? {
        return state.anchorPosition?.let { anchorPosition ->
            val anchorPage = state.closestPageToPosition(anchorPosition)
            anchorPage?.prevKey?.plus(1) ?: anchorPage?.nextKey?.minus(1)
        }
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, StandalonePost> {
        val page = params.key ?: 0

        // The server pages with a fixed page size, so every page must be requested with the same size,
        // even when Paging asks for a larger initial load.
        return metisService.getPosts(
            standalonePostsContext = context,
            pageSize = pageSize,
            pageNum = page,
            authToken = authToken,
            serverUrl = serverUrl
        )
            .map(
                mapSuccess = { loadedPosts ->
                    forwardedMessagesHandler.extractForwardedMessages(loadedPosts)
                    forwardedMessagesHandler.loadForwardedMessages(PostingType.POST)

                    LoadResult.Page(
                        data = loadedPosts,
                        prevKey = if (page > 0) page - 1 else null,
                        nextKey = if (loadedPosts.size == pageSize) page + 1 else null
                    )
                },
                mapFailure = { LoadResult.Error(it) }
            )
    }
}
