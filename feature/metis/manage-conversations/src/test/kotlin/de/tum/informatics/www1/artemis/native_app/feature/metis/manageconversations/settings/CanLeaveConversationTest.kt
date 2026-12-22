package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.settings

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.overview.canLeaveConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Who may leave a conversation follows the rule of the iOS app.
 */
@Category(UnitTest::class)
class CanLeaveConversationTest {

    @Test
    fun `a member can leave a normal channel`() {
        assertTrue(canLeaveConversation(ChannelChat(id = 1, isMember = true)))
    }

    @Test
    fun `a member can leave a private channel`() {
        assertTrue(canLeaveConversation(ChannelChat(id = 1, isMember = true, isPublic = false)))
    }

    @Test
    fun `a member can leave a tutorial group channel`() {
        assertTrue(canLeaveConversation(ChannelChat(id = 1, isMember = true, tutorialGroupId = 2)))
    }

    @Test
    fun `a moderator who did not create the channel can leave it`() {
        assertTrue(
            canLeaveConversation(
                ChannelChat(id = 1, isMember = true, isChannelModerator = true, hasChannelModerationRights = true)
            )
        )
    }

    @Test
    fun `the creator cannot leave a channel`() {
        assertFalse(canLeaveConversation(ChannelChat(id = 1, isMember = true, isCreator = true)))
    }

    @Test
    fun `nobody can leave a course-wide channel`() {
        assertFalse(canLeaveConversation(ChannelChat(id = 1, isMember = true, isCourseWide = true)))
    }

    @Test
    fun `a non-member cannot leave a channel`() {
        assertFalse(canLeaveConversation(ChannelChat(id = 1, isMember = false, hasChannelModerationRights = true)))
    }

    @Test
    fun `a member can leave a group chat`() {
        assertTrue(canLeaveConversation(GroupChat(id = 1, isMember = true)))
    }

    @Test
    fun `a non-member cannot leave a group chat`() {
        assertFalse(canLeaveConversation(GroupChat(id = 1, isMember = false)))
    }

    @Test
    fun `nobody can leave a one-to-one chat`() {
        assertFalse(canLeaveConversation(OneToOneChat(id = 1, isMember = true)))
    }
}
