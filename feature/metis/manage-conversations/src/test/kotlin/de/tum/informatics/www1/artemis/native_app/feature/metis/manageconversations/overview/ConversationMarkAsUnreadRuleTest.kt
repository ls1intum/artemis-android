package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.util.ConversationOverviewUtils
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Instant

@Category(UnitTest::class)
class ConversationMarkAsUnreadRuleTest {

    private val markable = ChannelChat(
        id = 1L,
        name = "general",
        lastMessageDate = Instant.fromEpochSeconds(1_000),
        unreadMessagesCount = 0L
    )

    @Test
    fun `a read conversation with a message that is neither archived nor muted can be marked`() {
        assertTrue(ConversationOverviewUtils.canMarkAsUnread(markable))
    }

    @Test
    fun `a missing unread count counts as nothing unread`() {
        assertTrue(ConversationOverviewUtils.canMarkAsUnread(markable.copy(unreadMessagesCount = null)))
    }

    @Test
    fun `a conversation without any message cannot be marked`() {
        assertFalse(ConversationOverviewUtils.canMarkAsUnread(markable.copy(lastMessageDate = null)))
    }

    @Test
    fun `a conversation with unread messages cannot be marked`() {
        assertFalse(ConversationOverviewUtils.canMarkAsUnread(markable.copy(unreadMessagesCount = 2L)))
    }

    @Test
    fun `an archived conversation cannot be marked`() {
        assertFalse(ConversationOverviewUtils.canMarkAsUnread(markable.copy(isHidden = true)))
    }

    @Test
    fun `a muted conversation cannot be marked`() {
        assertFalse(ConversationOverviewUtils.canMarkAsUnread(markable.copy(isMuted = true)))
    }
}
