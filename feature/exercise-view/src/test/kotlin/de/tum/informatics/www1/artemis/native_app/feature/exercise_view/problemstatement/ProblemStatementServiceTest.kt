package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.problemstatement

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.problemstatement.ProblemStatement
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.service.impl.ProblemStatementServiceImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ProblemStatementServiceTest {
    // A server that refused QUERY is remembered for all tests of the process.
    private var serverUrl = "https://artemis.example"
    private val context = object : ArtemisContextProvider {
        override val stateFlow
            get() = MutableStateFlow<ArtemisContext>(ArtemisContextImpl.LoggedIn(serverUrl, "token", "student"))
        override fun setCourseId(courseId: Long) = Unit
        override fun clearCourseId() = Unit
    }

    private val tasks = "[task][Sort](<testid>1</testid>,<testid>2</testid>) [task][Print](<testid>3</testid>)"
    private val result = ProblemStatement.Result(participationId = 7, resultId = 8, isSuccessful = false)

    private val requests = mutableListOf<HttpRequestData>()
    private var renderRequest = JsonObject(emptyMap())
    private var details = "[]"
    private var detailsStatus = HttpStatusCode.OK
    private var detailsFailure: IOException? = null
    private var renderStatus = HttpStatusCode.OK
    private var queryStatus: HttpStatusCode? = null

    @Test
    fun `the server renders the statement for the theme and the language of the app`() = runTest {
        val response = render(ProblemStatement("# Sorting", darkMode = true, language = "de", result = null))

        assertEquals(NetworkResponse.Response("<p>Sorting</p>"), response)
        val request = requests.single()
        assertEquals("QUERY", request.method.value)
        assertEquals("/api/exercise/problem-statement/render", request.url.encodedPath)
        assertTrue(request.headers[HttpHeaders.Cookie].orEmpty().contains("jwt=token"))
        assertEquals("# Sorting", renderRequest.getValue("markdown").jsonPrimitive.content)
        assertTrue(renderRequest.getValue("darkMode").jsonPrimitive.boolean)
        assertEquals("de", renderRequest.getValue("locale").jsonPrimitive.content)
        assertTrue(renderRequest.getValue("includeCss").jsonPrimitive.boolean)
        assertTrue(renderRequest.getValue("includeJs").jsonPrimitive.boolean)
        assertTrue(testResults().isEmpty())
    }

    @Test
    fun `an older server that refuses QUERY renders the statement with POST`() = runTest {
        serverUrl = "https://older-artemis.example"
        queryStatus = HttpStatusCode.BadRequest

        val responses = List(2) { render(ProblemStatement("# Sorting", darkMode = false, language = "en", result = null)) }

        assertEquals(List(2) { NetworkResponse.Response("<p>Sorting</p>") }, responses)
        assertEquals(listOf("QUERY", "POST", "POST"), requests.map { it.method.value })
        assertEquals("# Sorting", renderRequest.getValue("markdown").jsonPrimitive.content)
    }

    @Test
    fun `tasks show the results of the tests that the statement names`() = runTest {
        details = """[
            {"positive": true, "credits": 1.0, "testCase": {"id": 1, "testName": "testSort"}},
            {"positive": false, "detailText": "Wrong order", "testCase": {"id": 2, "testName": "testOrder"}},
            {"testCase": {"id": 3, "testName": "testPrint"}},
            {"positive": false, "testCase": {"id": 4, "testName": "testOther"}},
            {"positive": false, "detailText": "No test"}
        ]"""

        render(ProblemStatement(tasks, darkMode = false, language = "en", result = result))

        assertEquals("/api/assessment/participations/7/results/8/details", requests.first().url.encodedPath)
        assertEquals(mapOf(2L to false, 1L to true), testResults())
        val failedTest = renderRequest.getValue("testResults").jsonArray.first().jsonObject
        assertEquals("testOrder", failedTest.getValue("testName").jsonPrimitive.content)
        assertEquals("Wrong order", failedTest.getValue("message").jsonPrimitive.content)
    }

    @Test
    fun `all tests have passed if a successful result has no feedback`() = runTest {
        render(ProblemStatement(tasks, darkMode = false, language = "en", result = result.copy(isSuccessful = true)))

        assertEquals(mapOf(1L to true, 2L to true, 3L to true), testResults())
    }

    @Test
    fun `no more test results are sent than the server accepts`() = runTest {
        details = (1..101).joinToString(prefix = "[", postfix = "]") {
            """{"positive": ${it != 101}, "detailText": "${"a".repeat(6000)}", "testCase": {"id": $it, "testName": "test$it"}}"""
        }
        val markdown = (1..101).joinToString { "<testid>$it</testid>" }

        render(ProblemStatement(markdown, darkMode = false, language = "en", result = result))

        assertEquals(100, testResults().size)
        assertEquals(false, testResults()[101])
        val message = renderRequest.getValue("testResults").jsonArray.first().jsonObject.getValue("message")
        assertEquals(5000, message.jsonPrimitive.content.length)
    }

    @Test
    fun `the statement is shown without test results if the server does not give them`() = runTest {
        detailsStatus = HttpStatusCode.Forbidden

        val response = render(ProblemStatement(tasks, darkMode = false, language = "en", result = result))

        assertIs<NetworkResponse.Response<String>>(response)
        assertTrue(testResults().isEmpty())
    }

    @Test
    fun `test results that could not be loaded are not left out silently`() = runTest {
        detailsFailure = IOException("offline")

        assertIs<NetworkResponse.Failure<String>>(render(ProblemStatement(tasks, darkMode = false, language = "en", result = result)))
    }

    @Test
    fun `a refused request is a failure`() = runTest {
        renderStatus = HttpStatusCode.InternalServerError

        assertIs<NetworkResponse.Failure<String>>(render(ProblemStatement("# Sorting", darkMode = false, language = "en", result = null)))
    }

    private fun testResults(): Map<Long, Boolean> = (renderRequest.getValue("testResults") as JsonArray).associate {
        it.jsonObject.getValue("testId").jsonPrimitive.long to it.jsonObject.getValue("passed").jsonPrimitive.boolean
    }

    private suspend fun render(problemStatement: ProblemStatement): NetworkResponse<String> {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine { request ->
            requests += request
            if (request.method == HttpMethod.Get) {
                detailsFailure?.let { throw it }
                respond(details, detailsStatus, json)
            } else {
                renderRequest = Json.parseToJsonElement(request.body.toByteArray().decodeToString()).jsonObject
                respond("""{"html": "<p>Sorting</p>", "contentHash": "a"}""", queryStatus?.takeIf { request.method != HttpMethod.Post } ?: renderStatus, json)
            }
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
        val ktorProvider = object : KtorProvider {
            override val ktorClient = client
        }
        return ProblemStatementServiceImpl(ktorProvider, context).render(problemStatement)
    }
}
