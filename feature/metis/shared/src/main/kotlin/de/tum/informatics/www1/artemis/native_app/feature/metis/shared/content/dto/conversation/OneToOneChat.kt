package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation

import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.humanReadableTitle
import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("oneToOneChat")
data class OneToOneChat(
    override val id: Long = 0,
    override val creationDate: Instant? = null,
    override val lastMessageDate: Instant? = null,
    override val creator: ConversationUser? = null,
    override val lastReadDate: Instant? = null,
    override val unreadMessagesCount: Long? = 0L,
    override val isFavorite: Boolean = false,
    override val isHidden: Boolean = false,
    override val isMuted: Boolean = false,
    override val isCreator: Boolean = false,
    override val isMember: Boolean = false,
    override val numberOfMembers: Int = 0,
    val members: List<ConversationUser> = emptyList()
) : Conversation() {
    override val typeAsString: String = "oneToOneChat"

    /**
     * The other participant of this chat, or null if the members do not contain one (e.g. a
     * conversation DTO sent without members). Never falls back to the requesting user.
     */
    val partner: ConversationUser?
        get() = members.firstOrNull { !it.isRequestingUser }

    override fun withUnreadMessagesCount(unreadMessagesCount: Long): Conversation =
        copy(unreadMessagesCount = unreadMessagesCount)

    override fun withLastMessageDate(lastMessageDate: Instant): Conversation =
        copy(lastMessageDate = lastMessageDate)

    override fun filterPredicate(query: String): Boolean {
        return humanReadableTitle.contains(query, ignoreCase = true)
    }
}
