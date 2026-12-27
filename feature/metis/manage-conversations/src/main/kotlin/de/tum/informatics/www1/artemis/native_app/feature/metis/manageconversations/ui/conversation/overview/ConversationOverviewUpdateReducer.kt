package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview

import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation

/**
 * What the conversation overview has to do with its cached conversations for one [ConversationUpdate].
 */
internal sealed interface ConversationOverviewEffect {

    /** Store the given conversation, replacing a cached conversation with the same id. */
    data class Put(val conversation: Conversation) : ConversationOverviewEffect

    data class Remove(val conversationId: Long) : ConversationOverviewEffect

    /** The user is looking at the conversation, so the new message is marked as read on the server. */
    data class MarkRead(val conversationId: Long) : ConversationOverviewEffect

    data object Ignore : ConversationOverviewEffect
}

internal object ConversationOverviewUpdateReducer {

    /**
     * Decides how the overview reacts to [update].
     *
     * Known limitation: a new message that is already contained in the loaded conversations and whose
     * update arrives afterwards is counted twice. This applies to new posts and to replies alike.
     *
     * @param cachedConversations the conversations currently shown, by id.
     * @param clientId the id of the user of the app, null as long as it is unknown.
     * @param isConversationVisible whether the user currently looks at the conversation with the given id.
     */
    fun effectOf(
        update: ConversationUpdate,
        cachedConversations: Map<Long, Conversation>,
        clientId: Long?,
        isConversationVisible: (Long) -> Boolean
    ): ConversationOverviewEffect {
        return when (update) {
            // Handled by the view model, because they concern more than one conversation
            is ConversationsLoaded, is SilentReloadStarted, is ServerSentConversationsRead ->
                ConversationOverviewEffect.Ignore

            is MarkMessagesRead -> {
                val affectedConversation = cachedConversations[update.conversationId]
                    ?: return ConversationOverviewEffect.Ignore
                ConversationOverviewEffect.Put(affectedConversation.withUnreadMessagesCount(0L))
            }

            is ServerSentConversationUpdate -> {
                val conversation = update.update.conversation
                when (update.update.action) {
                    MetisCrudAction.CREATE, MetisCrudAction.UPDATE -> ConversationOverviewEffect.Put(conversation)
                    MetisCrudAction.DELETE -> ConversationOverviewEffect.Remove(conversation.id)
                    // The server sends a reduced conversation for a new reply, so only its id is used.
                    MetisCrudAction.NEW_MESSAGE -> newMessageEffect(
                        conversation.id,
                        cachedConversations,
                        isConversationVisible
                    )
                }
            }

            is ServerSentPostUpdate -> {
                val postUpdate = update.update
                if (postUpdate.action != MetisCrudAction.CREATE) return ConversationOverviewEffect.Ignore
                val conversationId = postUpdate.post.conversation?.id
                    ?: return ConversationOverviewEffect.Ignore
                val effect = newMessageEffect(conversationId, cachedConversations, isConversationVisible)
                if (effect !is ConversationOverviewEffect.Put) return effect

                // The server never counts the user's own messages as unread, e.g. sent from another device
                val authorId = postUpdate.post.author?.id
                val isOwnPost = authorId != null && authorId == clientId
                if (isOwnPost) return ConversationOverviewEffect.Ignore

                // The unread section orders by the latest message, so keep its date current.
                // A delayed event must not move the date back.
                val postDate = postUpdate.post.creationDate
                val lastMessageDate = effect.conversation.lastMessageDate
                    ?.let { maxOf(it, postDate) }
                    ?: postDate
                ConversationOverviewEffect.Put(effect.conversation.withLastMessageDate(lastMessageDate))
            }
        }
    }

    private fun newMessageEffect(
        conversationId: Long,
        cachedConversations: Map<Long, Conversation>,
        isConversationVisible: (Long) -> Boolean
    ): ConversationOverviewEffect {
        // Checked before the cache lookup, so a visible conversation is marked as read even if it is not cached.
        if (isConversationVisible(conversationId)) return ConversationOverviewEffect.MarkRead(conversationId)

        val existingConversation = cachedConversations[conversationId]
            ?: return ConversationOverviewEffect.Ignore
        return ConversationOverviewEffect.Put(
            existingConversation.withUnreadMessagesCount((existingConversation.unreadMessagesCount ?: 0) + 1)
        )
    }
}
