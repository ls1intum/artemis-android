package de.tum.informatics.www1.artemis.native_app.feature.iris.service

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContent
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessageRequest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisRunState
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.fullPath
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import org.hildan.krossbow.stomp.StompReceipt
import org.hildan.krossbow.stomp.headers.StompSendHeaders
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * The JSON has the form of Artemis 10.10.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IrisServiceTest {

    private val json = JsonProvider().applicationJsonConfiguration
    private val requests = mutableListOf<String>()
    private var status = HttpStatusCode.OK
    private var response = "{}"
    private var isOffline = false
    private val topics = mutableListOf<String>()
    private var frame = "{}"

    private val service = IrisServiceImpl(
        ktorProvider = object : KtorProvider {
            override val ktorClient = HttpClient(MockEngine { request ->
                requests += "${request.method.value} ${request.url.fullPath} ${request.body.toByteArray().decodeToString()}".trim()
                if (isOffline) throw IOException("offline")
                respond(response, status, headersOf(HttpHeaders.ContentType, "application/json"))
            }) {
                expectSuccess = true
                install(ContentNegotiation) { json(json) }
            }
        },
        artemisContextProvider = object : ArtemisContextProvider {
            override val stateFlow: StateFlow<ArtemisContext> =
                MutableStateFlow(ArtemisContextImpl.LoggedIn("https://artemis.example", "jwt", "alice"))

            override fun setCourseId(courseId: Long) = Unit
            override fun clearCourseId() = Unit
        },
        websocketProvider = object : WebsocketProvider {
            override val connectionState: Flow<WebsocketProvider.WebsocketConnectionState> = emptyFlow()
            override val isConnected: Flow<Boolean> = emptyFlow()

            @Suppress("UNCHECKED_CAST")
            override fun <T : Any> subscribe(
                topic: String,
                deserializer: DeserializationStrategy<T>
            ): Flow<WebsocketProvider.WebsocketData<T>> {
                topics += topic
                return flowOf(WebsocketProvider.WebsocketData.Message(json.decodeFromString(deserializer, frame)))
            }

            override fun <T : Any> subscribeMessage(topic: String, deserializer: DeserializationStrategy<T>): Flow<T> =
                emptyFlow()

            override suspend fun <T> convertAndSend(
                headers: StompSendHeaders,
                body: T,
                serializer: SerializationStrategy<T>
            ): StompReceipt? = null

            override fun requestTryReconnect() = Unit
        }
    )

    @Test
    fun `the chats of a course are read`() = runBlocking {
        response = """[
            {"id": 5, "entityId": 11, "entityName": "Lorem", "title": "Ipsum", "creationDate": "2026-12-01T10:00:00Z",
             "lastActivityDate": "2026-12-02T10:00:00Z", "mode": "LECTURE_CHAT"},
            {"id": 6, "entityId": 3, "creationDate": "2026-12-01T10:00:00Z", "mode": "SOMETHING_NEW"}
        ]"""

        val sessions = service.getSessions(3).orThrow()

        assertEquals(listOf("GET /api/iris/chat/courses/3/sessions/overview"), requests)
        assertEquals(listOf(IrisChatMode.Lecture, IrisChatMode.Unknown), sessions.map { it.mode })
        assertEquals("2026-12-02T10:00:00Z", sessions.first().lastUsed.toString())
        assertNull(sessions.last().title)
    }

    @Test
    fun `a question is sent with its context`() = runBlocking {
        response = """{"id": 1, "sender": "USER", "messageDifferentiator": 7}"""

        val message = service.sendMessage(
            5,
            IrisMessageRequest("Lorem?", messageDifferentiator = 7, context = IrisContext(IrisChatMode.Lecture, 11, "Lorem"))
        ).orThrow()

        assertEquals(
            listOf(
                "POST /api/iris/sessions/5/messages " +
                    """{"content":[{"textContent":"Lorem?","type":"text"}],"messageDifferentiator":7,""" +
                    """"pendingContext":{"mode":"LECTURE_CHAT","entityId":11},"uncommittedFiles":{}}"""
            ),
            requests
        )
        assertEquals(7, message.messageDifferentiator)
    }

    @Test
    fun `every other request uses the path of the server`() = runBlocking {
        response = """{"id": 5}"""
        service.getSession(3, 5).orThrow()
        service.createSession(3).orThrow()
        service.getCurrentSession(IrisChatMode.TextExercise, 7).orThrow()
        service.resendMessage(5, 1).orThrow()
        service.rateMessage(5, 2, helpful = true).orThrow()
        response = ""
        service.deleteSession(5).orThrow()
        response = """{"attachmentVersion": 4}"""
        assertEquals(4, service.getAttachmentVersion(9).orThrow())

        assertEquals(
            listOf(
                "GET /api/iris/chat/courses/3/sessions/5",
                "POST /api/iris/chat/sessions?courseId=3",
                "POST /api/iris/chat/sessions/current?mode=TEXT_EXERCISE_CHAT&entityId=7",
                "POST /api/iris/sessions/5/messages/1/resend",
                "PUT /api/iris/sessions/5/messages/2/helpful true",
                "DELETE /api/iris/chat/sessions/5",
                "GET /api/lecture/lecture-units/9/material-versions"
            ),
            requests
        )
    }

    @Test
    fun `failures tell whether the request may have been processed`() = runBlocking {
        suspend fun failure(answer: HttpStatusCode): IrisFailure {
            status = answer
            return assertIs<NetworkResponse.Failure<IrisMessage>>(service.resendMessage(5, 1)).irisFailure
        }

        assertEquals(IrisFailure.Forbidden, failure(HttpStatusCode.Forbidden))
        assertEquals(IrisFailure.RateLimited, failure(HttpStatusCode.TooManyRequests))
        assertEquals(IrisFailure.Rejected, failure(HttpStatusCode.BadRequest))
        assertEquals(IrisFailure.Unconfirmed, failure(HttpStatusCode.InternalServerError))
        assertEquals(IrisFailure.Unconfirmed, failure(HttpStatusCode.RequestTimeout))
        isOffline = true
        assertEquals(IrisFailure.Unconfirmed, failure(HttpStatusCode.OK))
    }

    @Test
    fun `a frame of a run is read`() = runBlocking {
        frame =
            """{"type": "MESSAGE", "runId": "run", "runState": "RUNNING", "final": false,
                "message": {"id": 2, "sender": "LLM", "sentAt": "2026-12-01T10:00:00.123+01:00", "final": false,
                            "content": [{"id": 1, "type": "text", "textContent": "Lorem"}]},
                "rateLimitInfo": {"currentMessageCount": 2, "rateLimit": 2, "rateLimitTimeframeHours": 5},
                "activities": [{"id": "a", "state": "RUNNING"}], "activitySeq": 1}"""

        val event = service.observe(5).first()
        val frame = assertIs<WebsocketProvider.WebsocketData.Message<IrisFrame>>(event).message

        assertEquals(listOf("/user/topic/iris/5"), topics)
        assertEquals(IrisRunState.Running, frame.runState)
        assertEquals(IrisSender.Iris, frame.message?.sender)
        assertEquals("Lorem", frame.message?.text)
        assertEquals(false, frame.message?.isAnswer)
    }

    @Test
    fun `values of a newer server do not make a frame unreadable`() {
        val frame: IrisFrame = json.decodeFromString(
            """{"type": "NEW", "runState": "PAUSED", "message": {"id": 2, "sender": "ROBOT", "content": []}}"""
        )

        assertNull(frame.runState)
        assertEquals(IrisSender.Unknown, frame.message?.sender)
    }

    @Test
    fun `a broken or unknown part does not hide the rest of a message`() {
        val message: IrisMessage = json.decodeFromString(
            """{"id": 2, "sender": "LLM", "content": [
                {"type": "json", "attributes": {"type": "pointOut", "parameters": {"page": 3}}},
                {"type": "json", "attributes": {"type": "solution-offer", "choices": []}},
                {"type": "json", "attributes": {"type": "mcq-set", "questions": [
                    {"question": "Lorem?", "options": [{"text": "A"}, {"text": "B"}]},
                    {"question": "Ipsum?", "options": [{"text": "A"}]}]}},
                {"type": "json", "attributes": {"type": "pointOut", "parameters":
                    {"lectureUnitId": 9, "lectureId": "wrong", "page": 3, "displayPage": 2, "timestamp": 61.5}}},
                7,
                {"type": "text", "textContent": "Dolor"}
            ]}"""
        )

        assertEquals(
            listOf(
                IrisContent.Quiz(listOf(IrisContent.Quiz.Question("Lorem?", listOf("A", "B")))),
                IrisContent.PointOut(9, null, 3, 2, 61.5, null),
                IrisContent.Text("Dolor")
            ),
            message.content
        )
    }

    @Test
    fun `a context switch is read`() {
        val message: IrisMessage = json.decodeFromString(
            """{"id": 2, "sender": "CTXSWAP", "content": [{"type": "json", "attributes":
                {"transition": "added", "entityMode": "LECTURE_CHAT", "entityId": 11, "name": "Lorem"}}]}"""
        )

        assertEquals(
            IrisContent.ContextSwitch(
                IrisContent.ContextSwitch.Transition.Added,
                IrisChatMode.Lecture,
                11,
                "Lorem"
            ),
            message.contextSwitch
        )
    }
}
