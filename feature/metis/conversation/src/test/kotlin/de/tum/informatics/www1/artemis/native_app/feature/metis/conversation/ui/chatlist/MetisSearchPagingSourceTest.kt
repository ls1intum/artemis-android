package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist

import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.testing.TestPager
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.util.ForwardedMessagesHandler
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisFilter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metistest.MetisServiceStub
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * The server pages messages with a Spring Pageable: page n holds the posts from n * size to (n + 1) * size.
 * The paging source must therefore request the same size for every page, whatever load size Paging asks for.
 */
@Category(UnitTest::class)
class MetisSearchPagingSourceTest {

    private val metisContext = MetisContext.Conversation(courseId = 1, conversationId = 2)

    private val config = PagingConfig(pageSize = PAGE_SIZE)

    @Test
    fun `refresh and appends load every post exactly once in order`() = runBlocking {
        val server = PagingServer(postCount = 85)
        val pager = TestPager(config, createPagingSource(server))

        pager.refresh(initialKey = 0)
        do {
            val page = pager.append()
        } while (page != null && (page as PagingSource.LoadResult.Page).nextKey != null)

        val loadedIds = pager.getPages().flatMap { it.data }.map { it.id }
        assertEquals((0L until 85L).toList(), loadedIds)
        assertEquals(List(5) { PAGE_SIZE }, server.requestedSizes)
        assertEquals(listOf(0, 1, 2, 3, 4), server.requestedPages)
        assertNull(pager.getPages().last().nextKey)
    }

    @Test
    fun `refresh at a later page requests that page and prepends the previous one`() = runBlocking {
        val server = PagingServer(postCount = 85)
        val pager = TestPager(config, createPagingSource(server))

        val refreshed = assertIs<PagingSource.LoadResult.Page<Int, StandalonePost>>(pager.refresh(initialKey = 2))
        val prepended = assertIs<PagingSource.LoadResult.Page<Int, StandalonePost>>(pager.prepend())

        assertEquals((40L until 60L).toList(), refreshed.data.map { it.id })
        assertEquals(1, refreshed.prevKey)
        assertEquals(3, refreshed.nextKey)
        assertEquals((20L until 40L).toList(), prepended.data.map { it.id })
        assertEquals(listOf(2, 1), server.requestedPages)
        assertEquals(listOf(PAGE_SIZE, PAGE_SIZE), server.requestedSizes)
    }

    @Test
    fun `refresh key is the page of the anchor`() = runBlocking {
        val server = PagingServer(postCount = 50)
        val pagingSource = createPagingSource(server)
        val pager = TestPager(config, pagingSource)

        pager.refresh(initialKey = 0)
        pager.append()
        pager.append()

        assertEquals(0, pagingSource.getRefreshKey(pager.getPagingState(anchorPosition = 5)))
        assertEquals(1, pagingSource.getRefreshKey(pager.getPagingState(anchorPosition = 25)))
        assertEquals(2, pagingSource.getRefreshKey(pager.getPagingState(anchorPosition = 45)))
    }

    @Test
    fun `empty result has neither previous nor next key`() = runBlocking {
        val server = PagingServer(postCount = 0)
        val pager = TestPager(config, createPagingSource(server))

        val page = assertIs<PagingSource.LoadResult.Page<Int, StandalonePost>>(pager.refresh(initialKey = 0))

        assertEquals(emptyList(), page.data)
        assertNull(page.prevKey)
        assertNull(page.nextKey)
    }

    @Test
    fun `exact multiple of the page size ends after an empty page`() = runBlocking {
        val server = PagingServer(postCount = 40)
        val pager = TestPager(config, createPagingSource(server))

        pager.refresh(initialKey = 0)
        pager.append()
        val last = assertIs<PagingSource.LoadResult.Page<Int, StandalonePost>>(pager.append())

        assertEquals(emptyList(), last.data)
        assertNull(last.nextKey)
        assertEquals(listOf(0, 1, 2), server.requestedPages)
        assertEquals((0L until 40L).toList(), pager.getPages().flatMap { it.data }.map { it.id })
    }

    @Test
    fun `a post created between two pages does not load a post twice`() = runBlocking {
        val server = PagingServer(postCount = 50)
        val pager = TestPager(config, createPagingSource(server))

        pager.refresh(initialKey = 0)
        server.addNewestPost(id = 100)
        pager.append()
        pager.append()

        assertEquals((0L until 50L).toList(), pager.getPages().flatMap { it.data }.map { it.id })
        assertEquals(listOf(0, 1, 2), server.requestedPages)
    }

    @Test
    fun `a page with only known posts still leads to the next page`() = runBlocking {
        val server = PagingServer(postCount = 50)
        val pager = TestPager(config, createPagingSource(server))

        pager.refresh(initialKey = 0)
        repeat(PAGE_SIZE) { server.addNewestPost(id = 100L + it) }
        val second = assertIs<PagingSource.LoadResult.Page<Int, StandalonePost>>(pager.append())
        pager.append()

        assertEquals(emptyList(), second.data)
        assertEquals((0L until 40L).toList(), pager.getPages().flatMap { it.data }.map { it.id })
    }

    private fun createPagingSource(server: PagingServer): MetisSearchPagingSource {
        return MetisSearchPagingSource(
            metisService = server,
            context = MetisService.StandalonePostsContext(
                metisContext = metisContext,
                filter = MetisFilter.All,
                query = "query"
            ),
            authToken = "token",
            serverUrl = "https://artemis.example",
            pageSize = PAGE_SIZE,
            forwardedMessagesHandler = ForwardedMessagesHandler(
                metisService = server,
                metisContext = metisContext,
                authToken = "token",
                serverUrl = "https://artemis.example"
            )
        )
    }

    /**
     * Pages a list of posts the way the server does.
     */
    private class PagingServer(
        postCount: Int
    ) : MetisService by MetisServiceStub() {

        private var posts = List(postCount) { index -> StandalonePost(id = index.toLong()) }

        fun addNewestPost(id: Long) {
            posts = listOf(StandalonePost(id = id)) + posts
        }

        val requestedPages = mutableListOf<Int>()

        val requestedSizes = mutableListOf<Int>()

        override suspend fun getPosts(
            standalonePostsContext: MetisService.StandalonePostsContext,
            pageSize: Int,
            pageNum: Int,
            authToken: String,
            serverUrl: String
        ): NetworkResponse<List<StandalonePost>> {
            requestedPages += pageNum
            requestedSizes += pageSize
            return NetworkResponse.Response(posts.drop(pageNum * pageSize).take(pageSize))
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}
