package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview

import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisPostDTO
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationReadDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation

sealed interface ConversationUpdate

data class ConversationsLoaded(
    val conversations: DataState<List<Conversation>>,
    val isSilentReload: Boolean
) : ConversationUpdate

/**
 * A reload starts that keeps the shown conversations until its response arrives.
 */
data object SilentReloadStarted : ConversationUpdate

data class MarkMessagesRead(val conversationId: Long) : ConversationUpdate

data class ServerSentConversationsRead(val update: ConversationReadDto) : ConversationUpdate

data class ServerSentConversationUpdate(val update: ConversationWebsocketDto) : ConversationUpdate

data class ServerSentPostUpdate(val update: MetisPostDTO) : ConversationUpdate

