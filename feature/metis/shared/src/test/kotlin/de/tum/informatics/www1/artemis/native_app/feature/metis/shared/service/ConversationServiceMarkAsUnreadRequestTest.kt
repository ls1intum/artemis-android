package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.impl.ConversationServiceImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationServiceMarkAsUnreadRequestTest {

    private val requests = mutableListOf<HttpRequestData>()

    private fun service(engine: MockEngine): ConversationServiceImpl {
        val client = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
        return ConversationServiceImpl(
            object : KtorProvider {
                override val ktorClient = client
            }
        )
    }

    @Test
    fun `newest messages are requested newest first with the page size the server reads`() = runBlocking<Unit> {
        val engine = MockEngine { request ->
            requests += request
            respond(
                """[{"id":21,"author":{"id":11},"creationDate":"2026-01-01T10:00:00Z"}]""",
                headers = headersOf(HttpHeaders.ContentType, "application/json")
            )
        }

        val response = service(engine).getNewestMessages(
            courseId = 7L,
            conversationId = 2L,
            count = 50,
            authToken = "token",
            serverUrl = "https://artemis.example"
        )

        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertEquals("/api/communication/courses/7/messages", request.url.encodedPath)
        assertEquals("2", request.url.parameters["conversationIds"])
        assertEquals("CREATION_DATE", request.url.parameters["postSortCriterion"])
        assertEquals("DESCENDING", request.url.parameters["sortingOrder"])
        assertEquals("0", request.url.parameters["page"])
        assertEquals("50", request.url.parameters["size"])
        assertEquals("false", request.url.parameters["markAsRead"])
        val messages = assertIs<NetworkResponse.Response<List<*>>>(response).data
        assertEquals(1, messages.size)
    }

    @Test
    fun `marking a message as unread patches the message of the conversation`() = runBlocking<Unit> {
        val engine = MockEngine { request ->
            requests += request
            respond("")
        }

        val response = service(engine).markMessageAsUnread(
            courseId = 7L,
            conversationId = 2L,
            messageId = 21L,
            authToken = "token",
            serverUrl = "https://artemis.example"
        )

        val request = requests.single()
        assertEquals(HttpMethod.Patch, request.method)
        assertEquals(
            "/api/communication/courses/7/conversations/2/messages/21/mark-as-unread",
            request.url.encodedPath
        )
        assertEquals(true, assertIs<NetworkResponse.Response<Boolean>>(response).data)
    }

    @Test
    fun `a rejected own message is a failure`() = runBlocking<Unit> {
        val engine = MockEngine { request ->
            requests += request
            respondError(HttpStatusCode.BadRequest)
        }

        val response = service(engine).markMessageAsUnread(
            courseId = 7L,
            conversationId = 2L,
            messageId = 23L,
            authToken = "token",
            serverUrl = "https://artemis.example"
        )

        assertIs<NetworkResponse.Failure<Boolean>>(response)
    }
}
