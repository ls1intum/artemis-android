package de.tum.informatics.www1.artemis.native_app.feature.search

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultType
import de.tum.informatics.www1.artemis.native_app.feature.search.service.impl.SearchServiceImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SearchServiceImplTest {

    private val requests = mutableListOf<HttpRequestData>()

    private val engine = MockEngine { request ->
        requests += request
        respond(
            """[{"id":"12","type":"exercise","title":"Sorting","metadata":{"courseId":3}}]""",
            headers = headersOf(HttpHeaders.ContentType, "application/json")
        )
    }

    private val ktorProvider = object : KtorProvider {
        override val ktorClient: HttpClient = HttpClient(engine) {
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
    }

    private val artemisContextProvider = object : ArtemisContextProvider {
        override val stateFlow: StateFlow<ArtemisContext> =
            MutableStateFlow(ArtemisContextImpl.LoggedIn("https://artemis.example/", "token", "user"))

        override fun setCourseId(courseId: Long) {}

        override fun clearCourseId() {}
    }

    private val service = SearchServiceImpl(ktorProvider, artemisContextProvider)

    @Test
    fun `a course search sends the term, the single courseId and the types`() = runBlocking {
        val response = service.search(
            types = listOf(SearchResultType.Lecture, SearchResultType.LectureUnit),
            courseId = 3,
            searchTerm = "sorting", limit = 25
        )

        val request = requests.single()
        assertEquals(HttpMethod.Get, request.method)
        assertTrue(request.url.encodedPath.endsWith("/api/search"))
        assertEquals("sorting", request.url.parameters["q"])
        assertEquals("25", request.url.parameters["limit"])
        assertEquals("3", request.url.parameters["courseId"])
        assertFalse(request.url.parameters.contains("courseIds"))
        assertEquals("lecture,lecture_unit", request.url.parameters["types"])

        val results = (response as NetworkResponse.Response).data
        assertEquals("12", results.single().id)
    }

    @Test
    fun `a global search without filter sends neither courseId nor types, and an empty term is still sent`() = runBlocking {
        service.search(types = null, courseId = null, searchTerm = "", limit = 25)

        val parameters = requests.single().url.parameters
        assertEquals("", parameters["q"])
        assertFalse(parameters.contains("courseId"))
        assertFalse(parameters.contains("types"))
    }
}
