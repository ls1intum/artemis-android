package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network

import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.impl.WebsocketTopic
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisPostDTO
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationReadDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.merge

fun WebsocketProvider.subscribeToConversationUpdates(userId: Long, courseId: Long): Flow<ConversationWebsocketDto> {
    val topic = WebsocketTopic.getConversationMetaUpdateTopic(courseId, userId)

    return subscribeMessage(topic, ConversationWebsocketDto.serializer())
}

/**
 * Emits the conversations of the course that the user has read, also on another device or in the browser.
 * Servers without this topic never send on it.
 */
fun WebsocketProvider.subscribeToConversationReads(userId: Long, courseId: Long): Flow<ConversationReadDto> {
    val topic = WebsocketTopic.getConversationReadTopic(courseId, userId)

    return subscribeMessage(topic, ConversationReadDto.serializer())
}


fun WebsocketProvider.subscribeToPostUpdates(
    courseId: Long,
    clientId: Long
): Flow<MetisPostDTO> {
    val courseWideTopic = WebsocketTopic.getCourseWideConversationUpdateTopic(courseId)
    val normalTopic = WebsocketTopic.getNormalConversationUpdateTopic(clientId)

    val courseWideUpdates = subscribeMessage(courseWideTopic, MetisPostDTO.serializer())
    val normalUpdates = subscribeMessage(normalTopic, MetisPostDTO.serializer())

    return merge(courseWideUpdates, normalUpdates)
}