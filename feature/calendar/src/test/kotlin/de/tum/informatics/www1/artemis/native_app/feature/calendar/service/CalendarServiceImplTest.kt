package de.tum.informatics.www1.artemis.native_app.feature.calendar.service

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent.Type
import de.tum.informatics.www1.artemis.native_app.feature.calendar.service.impl.CalendarServiceImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarServiceImplTest {

    private val requests = mutableListOf<HttpRequestData>()
    private var status = HttpStatusCode.OK
    private var body = "{}"

    private val ktorProvider = object : KtorProvider {
        override val ktorClient = HttpClient(MockEngine { request ->
            requests += request
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }) {
            expectSuccess = true
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }
    }

    private val session = SessionSnapshot(SessionToken("https://artemis.example/", "user", 1), 1, "secret")

    private fun load(): NetworkResponse<List<CalendarEvent>> = runBlocking {
        CalendarServiceImpl(ktorProvider).loadEvents(
            session = session,
            courseId = 3,
            months = listOf(YearMonth.of(2026, 12), YearMonth.of(2027, 1)),
            timeZone = ZoneId.of("Europe/Berlin")
        )
    }

    private fun loadedEvents() = assertIs<NetworkResponse.Response<List<CalendarEvent>>>(load()).data

    private fun event(type: String, title: String, end: String? = null) =
        """{"type":"$type","title":"$title","startDate":"2026-12-31T10:00:00+01:00"${end?.let { ""","endDate":"$it"""" }.orEmpty()}}"""

    @Test
    fun `the request goes to the server of the session with both months`() {
        load()

        val url = requests.single().url
        assertEquals("artemis.example", url.host)
        assertEquals("/api/calendar/courses/3/calendar-events", url.encodedPath)
        assertEquals(listOf("2026-12", "2027-01"), url.parameters.getAll("monthKeys"))
        assertEquals("Europe/Berlin", url.parameters["timeZone"])
        assertEquals("ENGLISH", url.parameters["language"])
        assertEquals("jwt=secret", requests.single().headers[HttpHeaders.Cookie])
    }

    @Test
    fun `of the dates of an exercise, only the due date is a deadline`() {
        val types = listOf("QUIZ", "TEXT", "MODELING", "PROGRAMMING", "FILE_UPLOAD").map { "${it}_EXERCISE" }
        body = types.joinToString(",", """{"2026-12-31":[""", "]}") { type ->
            listOf("Release: ", "Start: ", "Due: ", "Assessment due: ").joinToString(",") { event(type, "$it$type") }
        }

        val expected = types.map { CalendarEvent(Type.DEADLINE, it, Instant.parse("2026-12-31T09:00:00Z")) }
        assertEquals(expected, loadedEvents())
    }

    @Test
    fun `a synchronized quiz is a deadline without a prefix`() {
        body = """{"2026-12-31":[${event("QUIZ_EXERCISE", "Lorem", end = "2026-12-31T10:10:00+01:00")}]}"""

        assertEquals(Type.DEADLINE to "Lorem", loadedEvents().single().let { it.type to it.title })
    }

    @Test
    fun `exams and unknown types are left out, the events of all days are kept`() {
        body = """{"2026-12-30":[${event("LECTURE", "Lorem")},${event("EXAM", "Ipsum")}],
            "2026-12-31":[${event("TUTORIAL", "Dolor")},${event("NEW_TYPE", "Sit")}]}"""

        assertEquals(listOf(Type.LECTURE to "Lorem", Type.TUTORIAL to "Dolor"), loadedEvents().map { it.type to it.title })
    }

    @Test
    fun `an error of the server is a failure that keeps its status`() {
        status = HttpStatusCode.Forbidden

        val failure = assertIs<NetworkResponse.Failure<List<CalendarEvent>>>(load())
        assertEquals(HttpStatusCode.Forbidden, assertIs<ClientRequestException>(failure.exception).response.status)
    }
}
