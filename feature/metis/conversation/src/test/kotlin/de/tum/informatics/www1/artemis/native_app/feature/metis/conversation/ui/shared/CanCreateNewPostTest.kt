package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * The server rejects new posts in archived channels, and in announcement channels from users without
 * channel moderation rights, so the app must not offer a composer there.
 */
@Category(UnitTest::class)
class CanCreateNewPostTest {

    @Test
    fun `a student cannot post in an announcement channel`() {
        assertFalse(ChannelChat(isAnnouncementChannel = true, isMember = true).canCreateNewPost())
    }

    @Test
    fun `a user with channel moderation rights can post in an announcement channel`() {
        assertTrue(
            ChannelChat(
                isAnnouncementChannel = true,
                hasChannelModerationRights = true
            ).canCreateNewPost()
        )
    }

    @Test
    fun `nobody can post in an archived channel, not even with channel moderation rights`() {
        assertFalse(ChannelChat(isArchived = true, hasChannelModerationRights = true).canCreateNewPost())
        assertFalse(
            ChannelChat(
                isAnnouncementChannel = true,
                isArchived = true,
                hasChannelModerationRights = true
            ).canCreateNewPost()
        )
    }

    @Test
    fun `a student can post in a regular channel`() {
        assertTrue(ChannelChat(isMember = true).canCreateNewPost())
    }

    @Test
    fun `a user can post in a group chat and a one-to-one chat`() {
        assertTrue(GroupChat().canCreateNewPost())
        assertTrue(OneToOneChat().canCreateNewPost())
    }
}
