package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.thread

import androidx.compose.ui.test.onNodeWithTag
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.BaseChatUITest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.TEST_TAG_CAN_CREATE_REPLY
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The server lets every member answer in an announcement channel unless it is archived, so only new posts
 * are restricted there, not replies in a thread.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AnnouncementThreadComposerUiTest : BaseChatUITest() {

    @Test
    fun `a student can reply in a thread of an announcement channel`() {
        setupThreadUi(
            post = posts[0],
            conversation = ChannelChat(id = conversation.id, isAnnouncementChannel = true, isMember = true)
        )

        composeTestRule.onNodeWithTag(TEST_TAG_CAN_CREATE_REPLY).assertExists()
    }

    @Test
    fun `nobody can reply in a thread of an archived announcement channel`() {
        setupThreadUi(
            post = posts[0],
            conversation = ChannelChat(
                id = conversation.id,
                isAnnouncementChannel = true,
                isArchived = true,
                hasChannelModerationRights = true
            )
        )

        composeTestRule.onNodeWithTag(TEST_TAG_CAN_CREATE_REPLY).assertDoesNotExist()
    }
}
