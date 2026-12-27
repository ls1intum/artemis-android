package de.tum.informatics.www1.artemis.native_app.feature.iris

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider.WebsocketData
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessageRequest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSession
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import de.tum.informatics.www1.artemis.native_app.feature.iris.service.IrisService
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import java.io.IOException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.runBlocking

/**
 * Every answer can be replaced by a test. Without that, requests succeed and the chat is empty.
 */
internal class FakeIrisService : IrisService {

    val calls = mutableListOf<String>()
    val sent = mutableListOf<IrisMessageRequest>()
    val frames = Channel<WebsocketData<IrisFrame>>(Channel.UNLIMITED)

    var onGetSessions: suspend () -> NetworkResponse<List<IrisSessionSummary>> = { NetworkResponse.Response(emptyList()) }
    var onGetSession: suspend () -> NetworkResponse<IrisSession> = { NetworkResponse.Response(IrisSession(id = 1)) }
    var onCreate: suspend () -> NetworkResponse<IrisSession> = { NetworkResponse.Response(IrisSession(id = 9)) }
    var onDelete: suspend () -> NetworkResponse<Unit> = { NetworkResponse.Response(Unit) }
    var onSend: suspend (IrisMessageRequest) -> NetworkResponse<IrisMessage> = { offline() }
    var onResend: suspend () -> NetworkResponse<IrisMessage> = { offline() }
    var onRate: suspend (Boolean) -> NetworkResponse<IrisMessage> = { offline() }
    var onGetVersion: suspend () -> NetworkResponse<Int?> = { NetworkResponse.Response(null) }

    override suspend fun getSessions(courseId: Long): NetworkResponse<List<IrisSessionSummary>> {
        calls += "sessions"
        return onGetSessions()
    }

    override suspend fun getSession(courseId: Long, sessionId: Long): NetworkResponse<IrisSession> {
        calls += "session $sessionId"
        return onGetSession()
    }

    override suspend fun createSession(courseId: Long): NetworkResponse<IrisSession> {
        calls += "create"
        return onCreate()
    }

    override suspend fun getCurrentSession(mode: IrisChatMode, entityId: Long): NetworkResponse<IrisSession> {
        calls += "current $mode $entityId"
        return onCreate()
    }

    override suspend fun deleteSession(sessionId: Long): NetworkResponse<Unit> {
        calls += "delete $sessionId"
        return onDelete()
    }

    override suspend fun sendMessage(sessionId: Long, request: IrisMessageRequest): NetworkResponse<IrisMessage> {
        sent += request
        return onSend(request)
    }

    override suspend fun resendMessage(sessionId: Long, messageId: Long): NetworkResponse<IrisMessage> {
        calls += "resend $messageId"
        return onResend()
    }

    override suspend fun rateMessage(sessionId: Long, messageId: Long, helpful: Boolean): NetworkResponse<IrisMessage> {
        calls += "rate $messageId $helpful"
        return onRate(helpful)
    }

    override suspend fun getAttachmentVersion(lectureUnitId: Long): NetworkResponse<Int?> {
        calls += "version $lectureUnitId"
        return onGetVersion()
    }

    override fun observe(sessionId: Long): Flow<WebsocketData<IrisFrame>> = frames.receiveAsFlow()

    companion object {
        fun <T> offline(): NetworkResponse<T> = NetworkResponse.Failure(IOException("offline"))

        fun <T> refused(status: HttpStatusCode): NetworkResponse<T> = runBlocking {
            val client = HttpClient(MockEngine { respond("", status) }) { expectSuccess = true }
            NetworkResponse.Failure(runCatching { client.get("https://artemis.example") }.exceptionOrNull() as Exception)
        }
    }
}
