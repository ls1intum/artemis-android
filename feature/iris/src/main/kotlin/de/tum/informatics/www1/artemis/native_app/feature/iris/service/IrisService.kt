package de.tum.informatics.www1.artemis.native_app.feature.iris.service

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisFrame
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessageRequest
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSession
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.flow.Flow

interface IrisService {

    suspend fun getSessions(courseId: Long): NetworkResponse<List<IrisSessionSummary>>

    suspend fun getSession(courseId: Long, sessionId: Long): NetworkResponse<IrisSession>

    /**
     * Returns an existing chat instead of a new one if the user already has an empty one.
     */
    suspend fun createSession(courseId: Long): NetworkResponse<IrisSession>

    /**
     * The latest chat about a lecture or exercise, or a new one.
     */
    suspend fun getCurrentSession(mode: IrisChatMode, entityId: Long): NetworkResponse<IrisSession>

    suspend fun deleteSession(sessionId: Long): NetworkResponse<Unit>

    suspend fun sendMessage(sessionId: Long, request: IrisMessageRequest): NetworkResponse<IrisMessage>

    /**
     * Asks Iris again. The server only accepts the last message of the chat, and only if the user wrote it.
     */
    suspend fun resendMessage(sessionId: Long, messageId: Long): NetworkResponse<IrisMessage>

    suspend fun rateMessage(sessionId: Long, messageId: Long, helpful: Boolean): NetworkResponse<IrisMessage>

    /**
     * The version of the slides of a lecture unit, or null if it has none.
     */
    suspend fun getAttachmentVersion(lectureUnitId: Long): NetworkResponse<Int?>

    /**
     * What happens in the chat from now on. The server does not repeat what was missed while disconnected, so the chat
     * has to be loaded after every [WebsocketProvider.WebsocketData.Subscribe].
     */
    fun observe(sessionId: Long): Flow<WebsocketProvider.WebsocketData<IrisFrame>>
}

enum class IrisFailure {
    /** Iris is turned off, or the user has not agreed to the use of AI. */
    Forbidden,

    RateLimited,

    /** The server refused the request, so nothing happened. */
    Rejected,

    /** The request may have been processed although no answer arrived. */
    Unconfirmed
}

val NetworkResponse.Failure<*>.irisFailure: IrisFailure
    get() = when ((exception as? ClientRequestException)?.response?.status) {
        null,
        HttpStatusCode.RequestTimeout -> IrisFailure.Unconfirmed

        HttpStatusCode.Forbidden -> IrisFailure.Forbidden
        HttpStatusCode.TooManyRequests -> IrisFailure.RateLimited
        else -> IrisFailure.Rejected
    }
