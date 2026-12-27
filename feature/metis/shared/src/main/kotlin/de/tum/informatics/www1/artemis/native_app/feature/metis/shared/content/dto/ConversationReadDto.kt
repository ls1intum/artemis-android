package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto

import kotlinx.serialization.Serializable

/**
 * Sent by the server when the user has read conversations, e.g. on another device or in the browser.
 */
@Serializable
data class ConversationReadDto(
    val conversationIds: List<Long> = emptyList()
)
