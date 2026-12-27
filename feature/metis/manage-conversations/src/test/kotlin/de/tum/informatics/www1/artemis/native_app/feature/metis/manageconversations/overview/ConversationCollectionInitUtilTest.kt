package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.service.storage.ConversationPreferenceService
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationCollections
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationsOverviewSection
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.util.ConversationCollectionInitUtil
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import kotlin.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * The overview shows all conversations with unread messages in a section at the top and removes them from their other
 * sections. Muted conversations never count as unread and stay in their section, after the others.
 */
@Category(UnitTest::class)
class ConversationCollectionInitUtilTest {

    private val defaultPreferences = ConversationPreferenceService.Preferences(emptyMap())

    @Test
    fun `unread conversations are sorted by favourite, then type, then recency`() {
        val collections = collections(
            channel(1, unread = 1, lastMessage = 100),
            groupChat(2, unread = 1, lastMessage = 900),
            directChat(3, unread = 1, lastMessage = 100),
            directChat(4, unread = 1, lastMessage = 200),
            channel(5, unread = 1, lastMessage = 300),
            channel(6, unread = 1, favorite = true),
            groupChat(7, unread = 1, favorite = true),
            directChat(8)
        )

        assertEquals(listOf(7L, 6L, 4L, 3L, 2L, 5L, 1L), collections.ids(ConversationsOverviewSection.UNREAD))
    }

    @Test
    fun `conversations with the same date are ordered by id`() {
        val collections = collections(channel(9, unread = 1), channel(3, unread = 1), channel(5, unread = 1))

        assertEquals(listOf(3L, 5L, 9L), collections.ids(ConversationsOverviewSection.UNREAD))
    }

    @Test
    fun `conversations without a last message date come after dated ones of the same type`() {
        val collections = collections(
            channel(1, unread = 1, lastMessage = null),
            channel(2, unread = 1, lastMessage = 10)
        )

        assertEquals(listOf(2L, 1L), collections.ids(ConversationsOverviewSection.UNREAD))
    }

    @Test
    fun `a newer message moves a conversation up within its group`() {
        val older = channel(1, unread = 1, lastMessage = 100)
        val newer = channel(2, unread = 1, lastMessage = 200)

        val before = collections(older, newer)
        val after = collections(older.withLastMessageDate(Instant.fromEpochSeconds(300)), newer)

        assertEquals(listOf(2L, 1L), before.ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(1L, 2L), after.ids(ConversationsOverviewSection.UNREAD))
    }

    @Test
    fun `withLastMessageDate changes only the last message date`() {
        val chat = groupChat(1, unread = 3, favorite = true, lastMessage = 100)

        val updated = chat.withLastMessageDate(Instant.fromEpochSeconds(200))

        assertEquals((chat as GroupChat).copy(lastMessageDate = Instant.fromEpochSeconds(200)), updated)
    }

    @Test
    fun `unread conversations leave their own sections`() {
        val collections = collections(
            directChat(1, unread = 2),
            directChat(2),
            groupChat(3, unread = 1),
            groupChat(4),
            channel(5, unread = 1),
            channel(6),
            channel(7, unread = 3, name = "exercise-sorting"),
            channel(8, name = "exercise-graphs"),
            channel(9, unread = 1, name = "lecture-intro"),
            channel(10, name = "exam-final", unread = 1)
        )

        assertEquals(listOf(1L, 3L, 5L, 7L, 9L, 10L), collections.ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(2L), collections.ids(ConversationsOverviewSection.DIRECT_MESSAGES))
        assertEquals(listOf(4L), collections.ids(ConversationsOverviewSection.GROUP_CHATS))
        assertEquals(listOf(6L), collections.ids(ConversationsOverviewSection.CHANNELS))
        assertEquals(listOf(8L), collections.ids(ConversationsOverviewSection.EXERCISES))
        assertEquals(emptyList<Long>(), collections.ids(ConversationsOverviewSection.LECTURES))
        assertEquals(emptyList<Long>(), collections.ids(ConversationsOverviewSection.EXAMS))
        assertEquals(collections.conversations.map { it.id }.distinct(), collections.conversations.map { it.id })
    }

    @Test
    fun `unread conversations are removed from favourites, read favourites stay duplicated`() {
        val collections = collections(
            channel(1, unread = 1, favorite = true),
            channel(2, favorite = true),
            channel(3, unread = 1, favorite = true, hidden = true)
        )

        assertEquals(listOf(1L), collections.ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(2L, 3L), collections.ids(ConversationsOverviewSection.FAVORITES))
        assertEquals(listOf(2L), collections.ids(ConversationsOverviewSection.CHANNELS))
        assertEquals(listOf(3L), collections.ids(ConversationsOverviewSection.HIDDEN))
    }

    @Test
    fun `archived conversations are not shown as unread`() {
        val collections = collections(groupChat(1, unread = 3, hidden = true), channel(2, unread = 1, hidden = true))

        assertEquals(emptyList<Long>(), collections.ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(1L, 2L), collections.ids(ConversationsOverviewSection.HIDDEN))
    }

    @Test
    fun `a muted conversation with unread messages stays in its section after the others`() {
        val collections = collections(channel(1, unread = 4, muted = true), channel(2), channel(3, unread = 1))

        assertEquals(listOf(3L), collections.ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(2L, 1L), collections.ids(ConversationsOverviewSection.CHANNELS))
    }

    @Test
    fun `muted conversations come last in every section and keep their order otherwise`() {
        val collections = collections(
            channel(1),
            channel(2, muted = true),
            channel(3),
            channel(4, muted = true),
            groupChat(5, muted = true, favorite = true),
            groupChat(6, favorite = true),
            directChat(7, muted = true, hidden = true),
            directChat(8, hidden = true)
        )

        assertEquals(listOf(1L, 3L, 2L, 4L), collections.ids(ConversationsOverviewSection.CHANNELS))
        assertEquals(listOf(6L, 5L), collections.ids(ConversationsOverviewSection.GROUP_CHATS))
        assertEquals(listOf(6L, 5L), collections.ids(ConversationsOverviewSection.FAVORITES))
        assertEquals(listOf(8L, 7L), collections.ids(ConversationsOverviewSection.HIDDEN))
    }

    @Test
    fun `conversations without unread messages stay in their section`() {
        val collections = collections(channel(1), channel(2, unread = 1), channel(3, unread = null))

        assertEquals(listOf(2L), collections.ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(1L, 3L), collections.ids(ConversationsOverviewSection.CHANNELS))
    }

    @Test
    fun `a conversation returns to its section once it is read, muted or archived`() {
        val unread = channel(1, unread = 2)
        val read = unread.withUnreadMessagesCount(0)
        val muted = (unread as ChannelChat).copy(isMuted = true)
        val archived = unread.copy(isHidden = true)

        assertEquals(listOf(1L), collections(unread).ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(1L), collections(read).ids(ConversationsOverviewSection.CHANNELS))
        assertEquals(listOf(1L), collections(muted).ids(ConversationsOverviewSection.CHANNELS))
        assertEquals(listOf(1L), collections(archived).ids(ConversationsOverviewSection.HIDDEN))
        assertEquals(emptyList<Long>(), collections(read, muted, archived).ids(ConversationsOverviewSection.UNREAD))
    }

    @Test
    fun `the unread filter keeps the unread section`() {
        val collections = collections(directChat(1, unread = 1), directChat(2), channel(3, unread = 1), channel(4))
            .filterUnread()

        assertEquals(listOf(1L, 3L), collections.ids(ConversationsOverviewSection.UNREAD))
        assertEquals(emptyList<Long>(), collections.ids(ConversationsOverviewSection.CHANNELS))
        assertEquals(emptyList<Long>(), collections.ids(ConversationsOverviewSection.DIRECT_MESSAGES))
    }

    @Test
    fun `search, recent and unresolved filters apply to the unread section`() {
        val alpha = channel(1, unread = 1, name = "alpha")
        val beta = channel(2, unread = 1, name = "beta")
        val collections = collections(alpha, beta)

        assertEquals(listOf(2L), collections.filtered("bet").ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(1L), collections.filterRecent(listOf(alpha)).ids(ConversationsOverviewSection.UNREAD))
        assertEquals(listOf(2L), collections.filterUnresolved(listOf(beta)).ids(ConversationsOverviewSection.UNREAD))
    }

    @Test
    fun `the unread section is first and expanded by default`() {
        val collections = collections(channel(1, unread = 1))

        assertEquals(ConversationsOverviewSection.UNREAD, collections.collections.first().section)
        assertTrue(collections.section(ConversationsOverviewSection.UNREAD).isExpanded)
    }

    @Test
    fun `the unread section respects the stored collapsed state unless a search is active`() {
        val preferences = ConversationPreferenceService.Preferences(
            mapOf(ConversationsOverviewSection.UNREAD to false)
        )
        val conversations = listOf(channel(1, unread = 1))

        val collapsed = ConversationCollectionInitUtil.fromConversationList(conversations, preferences)
        val searching = ConversationCollectionInitUtil.fromConversationList(conversations, preferences, filterActive = true)

        assertFalse(collapsed.section(ConversationsOverviewSection.UNREAD).isExpanded)
        assertTrue(searching.section(ConversationsOverviewSection.UNREAD).isExpanded)
    }

    private fun collections(vararg conversations: Conversation): ConversationCollections =
        ConversationCollectionInitUtil.fromConversationList(conversations.toList(), defaultPreferences)

    private fun ConversationCollections.section(
        section: ConversationsOverviewSection
    ): ConversationCollections.ConversationCollection<out Conversation> =
        collections.first { it.section == section }

    private fun ConversationCollections.ids(section: ConversationsOverviewSection): List<Long> =
        section(section).conversations.map { it.id }

    private fun channel(
        id: Long,
        unread: Long? = 0,
        muted: Boolean = false,
        favorite: Boolean = false,
        hidden: Boolean = false,
        name: String = "general-$id",
        lastMessage: Long? = 0
    ): Conversation = ChannelChat(
        id = id,
        unreadMessagesCount = unread,
        isMuted = muted,
        isFavorite = favorite,
        isHidden = hidden,
        name = name,
        lastMessageDate = lastMessage?.let(Instant::fromEpochSeconds)
    )

    private fun groupChat(
        id: Long,
        unread: Long? = 0,
        muted: Boolean = false,
        favorite: Boolean = false,
        hidden: Boolean = false,
        lastMessage: Long? = 0
    ): Conversation = GroupChat(
        id = id,
        unreadMessagesCount = unread,
        isMuted = muted,
        isFavorite = favorite,
        isHidden = hidden,
        lastMessageDate = lastMessage?.let(Instant::fromEpochSeconds)
    )

    private fun directChat(
        id: Long,
        unread: Long? = 0,
        muted: Boolean = false,
        favorite: Boolean = false,
        hidden: Boolean = false,
        lastMessage: Long? = 0
    ): Conversation = OneToOneChat(
        id = id,
        unreadMessagesCount = unread,
        isMuted = muted,
        isFavorite = favorite,
        isHidden = hidden,
        lastMessageDate = lastMessage?.let(Instant::fromEpochSeconds)
    )
}
