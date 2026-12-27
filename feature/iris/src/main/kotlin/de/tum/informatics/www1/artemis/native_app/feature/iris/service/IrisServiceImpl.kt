package de.tum.informatics.www1.artemis.native_app.feature.iris.service

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedServiceImpl
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessageRequest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSession
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

internal class IrisServiceImpl(
    ktorProvider: KtorProvider,
    artemisContextProvider: ArtemisContextProvider,
    private val websocketProvider: WebsocketProvider
) : LoggedInBasedServiceImpl(ktorProvider, artemisContextProvider), IrisService {

    override suspend fun getSessions(courseId: Long): NetworkResponse<List<IrisSessionSummary>> = getRequest {
        url { appendPathSegments(*Api.Iris.Chat.path, "courses", courseId.toString(), "sessions", "overview") }
    }

    override suspend fun getSession(courseId: Long, sessionId: Long): NetworkResponse<IrisSession> = getRequest {
        url { appendPathSegments(*Api.Iris.Chat.path, "courses", courseId.toString(), "sessions", sessionId.toString()) }
    }

    override suspend fun createSession(courseId: Long): NetworkResponse<IrisSession> = postRequest {
        url { appendPathSegments(*Api.Iris.Chat.path, "sessions") }
        parameter("courseId", courseId)
    }

    override suspend fun getCurrentSession(mode: IrisChatMode, entityId: Long): NetworkResponse<IrisSession> = postRequest {
        url { appendPathSegments(*Api.Iris.Chat.path, "sessions", "current") }
        parameter("mode", IrisChatMode.serializer().descriptor.getElementName(mode.ordinal))
        parameter("entityId", entityId)
    }

    override suspend fun deleteSession(sessionId: Long): NetworkResponse<Unit> = deleteRequest {
        url { appendPathSegments(*Api.Iris.Chat.path, "sessions", sessionId.toString()) }
    }

    override suspend fun sendMessage(
        sessionId: Long,
        request: IrisMessageRequest
    ): NetworkResponse<IrisMessage> = postRequest {
        url { appendPathSegments(*Api.Iris.Sessions.path, sessionId.toString(), "messages") }
        setBody(request)
    }

    override suspend fun resendMessage(sessionId: Long, messageId: Long): NetworkResponse<IrisMessage> = postRequest {
        url { appendPathSegments(*messagePath(sessionId, messageId), "resend") }
    }

    override suspend fun rateMessage(
        sessionId: Long,
        messageId: Long,
        helpful: Boolean
    ): NetworkResponse<IrisMessage> = putRequest {
        url { appendPathSegments(*messagePath(sessionId, messageId), "helpful") }
        setBody(helpful)
    }

    override suspend fun getAttachmentVersion(lectureUnitId: Long): NetworkResponse<Int?> =
        getRequest<MaterialVersions> {
            url {
                appendPathSegments(*Api.Lecture.path, "lecture-units", lectureUnitId.toString(), "material-versions")
            }
        }.bind { it.attachmentVersion }

    override fun observe(sessionId: Long): Flow<WebsocketProvider.WebsocketData<IrisFrame>> =
        websocketProvider.subscribe(WebsocketTopic.getIrisSessionTopic(sessionId), IrisFrame.serializer())

    private fun messagePath(sessionId: Long, messageId: Long): Array<String> =
        arrayOf(*Api.Iris.Sessions.path, sessionId.toString(), "messages", messageId.toString())

    @Serializable
    private data class MaterialVersions(val attachmentVersion: Int? = null)
}
