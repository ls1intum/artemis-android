package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame

@Category(UnitTest::class)
class SinglePostResultTest {

    @Test
    fun `empty search result means the post is unavailable`() {
        val result = NetworkResponse.Response(emptyList<StandalonePost>()).toSinglePost()

        val failure = assertIs<NetworkResponse.Failure<StandalonePost>>(result)
        assertIs<PostUnavailableException>(failure.exception)
    }

    @Test
    fun `single search result is returned`() {
        val post = StandalonePost(id = 51)

        val result = NetworkResponse.Response(listOf(post)).toSinglePost()

        assertEquals(NetworkResponse.Response(post), result)
    }

    @Test
    fun `multiple search results are an ordinary failure`() {
        val result = NetworkResponse.Response(listOf(StandalonePost(id = 51), StandalonePost(id = 52))).toSinglePost()

        val failure = assertIs<NetworkResponse.Failure<StandalonePost>>(result)
        assertIs<RuntimeException>(failure.exception)
        assert(failure.exception !is PostUnavailableException)
    }

    @Test
    fun `network failure is passed through`() {
        val exception = IllegalStateException("offline")

        val result = NetworkResponse.Failure<List<StandalonePost>>(exception).toSinglePost()

        val failure = assertIs<NetworkResponse.Failure<StandalonePost>>(result)
        assertSame(exception, failure.exception)
    }
}
