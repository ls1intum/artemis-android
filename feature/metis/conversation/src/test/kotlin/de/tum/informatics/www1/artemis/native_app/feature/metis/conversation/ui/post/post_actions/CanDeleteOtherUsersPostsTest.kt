package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

/**
 * The server lets a user delete posts of others only in channels with channel moderation rights,
 * so the app must not offer it anywhere else (a group chat creator got a 403 before).
 */
@Category(UnitTest::class)
class CanDeleteOtherUsersPostsTest {

    @Test
    fun `the creator of a group chat cannot delete posts of others`() {
        assertFalse(canDeleteOtherUsersPosts(GroupChat(isCreator = true)))
    }

    @Test
    fun `a participant of a one-to-one chat cannot delete posts of others`() {
        assertFalse(canDeleteOtherUsersPosts(OneToOneChat(isCreator = true)))
    }

    @Test
    fun `a channel moderator can delete posts of others`() {
        assertTrue(canDeleteOtherUsersPosts(ChannelChat(isChannelModerator = true)))
    }

    @Test
    fun `an instructor with channel moderation rights who is not a moderator can delete posts of others`() {
        assertTrue(
            canDeleteOtherUsersPosts(
                ChannelChat(
                    hasChannelModerationRights = true,
                    isChannelModerator = false
                )
            )
        )
    }

    @Test
    fun `a plain channel member cannot delete posts of others`() {
        assertFalse(canDeleteOtherUsersPosts(ChannelChat(isMember = true)))
    }
}
