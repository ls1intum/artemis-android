package de.tum.informatics.www1.artemis.native_app.core.data.service

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ResponseException
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.appendPathSegments
import io.ktor.http.content.TextContent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** The servers that refused QUERY are remembered for the whole process, so every test uses a server of its own. */
@Category(UnitTest::class)
class QueryRequestTest {

    private val requests = mutableListOf<String>()

    private fun client(expectSuccess: Boolean = true, status: (method: String) -> HttpStatusCode) =
        HttpClient(
            MockEngine { request ->
                requests += "${request.method.value} ${request.url} ${(request.body as TextContent).text}"
                respond("", status(request.method.value))
            }
        ) { this.expectSuccess = expectSuccess }

    private suspend fun HttpClient.load(serverUrl: String): HttpResponse = queryOrPost(serverUrl) {
        url { appendPathSegments("api", "read") }
        setBody("[1]")
    }

    @Test
    fun `a server that knows QUERY gets no POST`() = runTest {
        val client = client { HttpStatusCode.OK }

        repeat(2) { client.load("https://new.example") }

        assertEquals(List(2) { "QUERY https://new.example/api/read [1]" }, requests)
    }

    @Test
    fun `a server that refuses QUERY gets the same request as POST and no other QUERY`() = runTest {
        listOf(HttpStatusCode.BadRequest, HttpStatusCode.MethodNotAllowed).forEach { refusal ->
            listOf(true, false).forEach { expectSuccess ->
                requests.clear()
                val server = "https://old-${refusal.value}-$expectSuccess.example"
                val client = client(expectSuccess) { if (it == "QUERY") refusal else HttpStatusCode.OK }

                repeat(2) { assertEquals(HttpStatusCode.OK, client.load(server).status) }

                assertEquals(
                    listOf("QUERY $server/api/read [1]", "POST $server/api/read [1]", "POST $server/api/read [1]"),
                    requests
                )
            }
        }
    }

    @Test
    fun `the answer of one server does not count for another one`() = runTest {
        client { if (it == "QUERY") HttpStatusCode.BadRequest else HttpStatusCode.OK }.load("https://first.example")
        requests.clear()

        client { HttpStatusCode.OK }.load("https://second.example")

        assertEquals(listOf("QUERY https://second.example/api/read [1]"), requests)
    }

    @Test
    fun `a wrong request does not count as a server without QUERY`() = runTest {
        val server = "https://wrong-request.example"
        assertFailsWith<ResponseException> { client { HttpStatusCode.BadRequest }.load(server) }
        requests.clear()

        client { HttpStatusCode.OK }.load(server)

        assertEquals(listOf("QUERY $server/api/read [1]"), requests)
    }

    @Test
    fun `other errors are not sent again as POST`() = runTest {
        val server = "https://error.example"

        assertFailsWith<ResponseException> { client { HttpStatusCode.Unauthorized }.load(server) }
        val response = client(expectSuccess = false) { HttpStatusCode.InternalServerError }.load(server)

        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertEquals(List(2) { "QUERY $server/api/read [1]" }, requests)
    }
}
