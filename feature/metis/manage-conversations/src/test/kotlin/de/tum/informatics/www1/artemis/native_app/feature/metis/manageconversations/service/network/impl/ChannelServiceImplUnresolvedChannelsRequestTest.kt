package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.network.impl

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The server reads the page of a Spring Pageable from "page" and its size from "size".
 */
@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class ChannelServiceImplUnresolvedChannelsRequestTest {

    private val artemisContextProvider = object : ArtemisContextProvider {
        override val stateFlow: StateFlow<ArtemisContext> = MutableStateFlow(
            ArtemisContextImpl.Course(
                serverUrl = "https://artemis.example",
                authToken = "token",
                loginName = "student",
                courseId = 1
            )
        )

        override fun setCourseId(courseId: Long) {}

        override fun clearCourseId() {}
    }

    @Test
    fun `getUnresolvedChannels requests the first page with a size of 50`() = runBlocking {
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
        val service = ChannelServiceImpl(
            ktorProvider = object : KtorProvider {
                override val ktorClient = client
            },
            artemisContextProvider = artemisContextProvider
        )

        try {
            val result = service.getUnresolvedChannels(channelIds = listOf(3, 4))

            assertIs<NetworkResponse.Response<*>>(result)
        } finally {
            client.close()
        }

        val parameters = requests.single().url.parameters
        assertEquals("/api/communication/courses/1/messages", requests.single().url.encodedPath)
        assertEquals("3,4", parameters["conversationIds"])
        assertEquals("0", parameters["page"])
        assertEquals("50", parameters["size"])
        assertEquals("false", parameters["markAsRead"])
    }
}
