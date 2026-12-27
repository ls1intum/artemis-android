package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.util

import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationCollections
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationCollections.ConversationCollection
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationsOverviewSection
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat

object ConversationCollectionInitUtil {

    fun fromConversationList(
        conversations: List<Conversation>,
        preferences: ConversationPreferenceService.Preferences,
        filterActive: Boolean = false
    ): ConversationCollections {
        val notHidden = conversations.filter { !it.isHidden }
        val unread = notHidden
            .filter(::hasUnreadMessages)
            .sortedWith(unreadOrder)
        val unreadIds = unread.map { it.id }.toSet()
        // Each unread conversation appears only in the unread section. The other sections keep the order of this
        // list, so muted conversations come last in each of them.
        val listed = mutedLast(notHidden.filter { it.id !in unreadIds })

        return ConversationCollections(
            collections = listOf(
                ConversationCollection(
                    section = ConversationsOverviewSection.UNREAD,
                    conversations = unread,
                    isExpanded = filterActive || preferences.isExpanded(ConversationsOverviewSection.UNREAD),
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.FAVORITES,
                    conversations = mutedLast(conversations.filter { it.isFavorite && it.id !in unreadIds }),
                    isExpanded = preferences.isExpanded(ConversationsOverviewSection.FAVORITES),
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.CHANNELS,
                    conversations = listed.filterIsInstance<ChannelChat>()
                        .filter {
                            !it.filterPredicate("exercise") && !it.filterPredicate("lecture") && !it.filterPredicate("exam")
                        },
                    isExpanded = filterActive || preferences.isExpanded(ConversationsOverviewSection.CHANNELS),
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.EXERCISES,
                    conversations = listed.filter {
                        it is ChannelChat && it.filterPredicate("exercise")
                    }.map { it as ChannelChat },
                    isExpanded = filterActive || preferences.isExpanded(ConversationsOverviewSection.EXERCISES),
                    showPrefix = false
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.LECTURES,
                    conversations = listed.filter {
                        it is ChannelChat && it.filterPredicate("lecture")
                    }.map { it as ChannelChat },
                    isExpanded = filterActive || preferences.isExpanded(ConversationsOverviewSection.LECTURES),
                    showPrefix = false
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.EXAMS,
                    conversations = listed.filter {
                        it is ChannelChat && it.filterPredicate("exam")
                    }.map { it as ChannelChat },
                    isExpanded = filterActive || preferences.isExpanded(ConversationsOverviewSection.EXAMS),
                    showPrefix = false
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.GROUP_CHATS,
                    conversations = listed.filterIsInstance<GroupChat>(),
                    isExpanded = filterActive || preferences.isExpanded(ConversationsOverviewSection.GROUP_CHATS)
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.DIRECT_MESSAGES,
                    conversations = listed.filterIsInstance<OneToOneChat>(),
                    isExpanded = filterActive || preferences.isExpanded(ConversationsOverviewSection.DIRECT_MESSAGES)
                ),
                ConversationCollection(
                    section = ConversationsOverviewSection.HIDDEN,
                    conversations = mutedLast(conversations.filter { it.isHidden }),
                    isExpanded = preferences.isExpanded(ConversationsOverviewSection.HIDDEN),
                ),
            )
        )
    }

    /**
     * Muted conversations never count as unread; they stay in their own section.
     */
    private fun hasUnreadMessages(conversation: Conversation): Boolean =
        (conversation.unreadMessagesCount ?: 0) > 0 && !conversation.isMuted

    /**
     * Favourites first, then direct chats, group chats and channels, and within these the most recent message first.
     * The id decides between conversations that are equal otherwise.
     */
    private val unreadOrder: Comparator<Conversation> =
        compareByDescending<Conversation> { it.isFavorite }
            .thenBy { typeRank(it) }
            .thenByDescending { it.lastMessageDate }
            .thenBy { it.id }

    private fun typeRank(conversation: Conversation): Int = when (conversation) {
        is OneToOneChat -> 0
        is GroupChat -> 1
        is ChannelChat -> 2
    }

    /**
     * Muted conversations after all others. Within these groups the order stays as it is.
     */
    private fun <T : Conversation> mutedLast(conversations: List<T>): List<T> =
        conversations.filter { !it.isMuted } + conversations.filter { it.isMuted }
}