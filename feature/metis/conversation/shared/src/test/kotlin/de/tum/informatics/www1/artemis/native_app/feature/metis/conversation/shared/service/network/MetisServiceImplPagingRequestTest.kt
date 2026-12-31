package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisFilter
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs

/**
 * The server reads the page of a Spring Pageable from "page" and its size from "size".
 */
@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class MetisServiceImplPagingRequestTest {

    @Test
    fun `getPosts sends the page size as size`() = runBlocking {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { request ->
            requests += request
            respond(
                content = "[]",
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
        val service = MetisServiceImpl(
            object : KtorProvider {
                override val ktorClient = client
            }
        )

        try {
            val result = service.getPosts(
                standalonePostsContext = MetisService.StandalonePostsContext(
                    metisContext = MetisContext.Conversation(courseId = 1, conversationId = 2),
                    filter = MetisFilter.All,
                    query = null
                ),
                pageSize = 30,
                pageNum = 2,
                authToken = "token",
                serverUrl = "https://artemis.example"
            )

            assertIs<NetworkResponse.Response<*>>(result)
        } finally {
            client.close()
        }

        val parameters = requests.single().url.parameters
        assertEquals("/api/communication/courses/1/messages", requests.single().url.encodedPath)
        assertEquals("2", parameters["page"])
        assertEquals("30", parameters["size"])
        assertFalse(parameters.contains("pageSize"))
        assertEquals("false", parameters["markAsRead"])
    }
}
