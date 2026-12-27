package de.tum.informatics.www1.artemis.native_app.core.data.service.network.impl

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseServiceImplContentFailureTest {

    @Test
    fun `a course without content is complete`() {
        assertEquals(emptySet(), load().failedContent)
    }

    @Test
    fun `the course is loaded and names the content that failed`() {
        val withoutExercises = load("exercises-for-overview")
        assertEquals("Course", withoutExercises.title)
        assertEquals(setOf(Course.Content.EXERCISES), withoutExercises.failedContent)

        val withoutLectures = load("lectures-for-overview")
        assertEquals("Course", withoutLectures.title)
        assertEquals(setOf(Course.Content.LECTURES), withoutLectures.failedContent)
    }

    @Test
    fun `the lectures are unknown if the tabs could not be loaded`() {
        assertEquals(
            setOf(Course.Content.AVAILABLE_TABS, Course.Content.LECTURES),
            load("available-tabs").failedContent
        )
    }

    private fun load(failingEndpoint: String? = null): Course = runBlocking {
        val engine = MockEngine { request ->
            val endpoint = request.url.encodedPath.substringAfterLast('/')
            if (endpoint == failingEndpoint) {
                respondError(HttpStatusCode.InternalServerError)
            } else {
                respond(
                    content = when (endpoint) {
                        "for-overview" -> """{"id": 1, "title": "Course"}"""
                        "available-tabs" -> """{"lectures": true}"""
                        "exercises-for-overview" -> """{"exercises": []}"""
                        else -> "[]"
                    },
                    headers = headersOf(HttpHeaders.ContentType, "application/json")
                )
            }
        }
        val client = HttpClient(engine) {
            expectSuccess = true
            install(ContentNegotiation) { json(JsonProvider().applicationJsonConfiguration) }
        }

        client.use {
            CourseServiceImpl(
                ktorProvider = object : KtorProvider {
                    override val ktorClient = client
                },
                artemisContextProvider = object : ArtemisContextProvider {
                    override val stateFlow = MutableStateFlow<ArtemisContext>(
                        ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student")
                    )

                    override fun setCourseId(courseId: Long) = Unit

                    override fun clearCourseId() = Unit
                }
            ).getCourseWithContent(1).orThrow()
        }
    }
}
