package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.BaseChatUITest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.TEST_TAG_CAN_CREATE_REPLY
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class MetisChatListEmptyStateUiTest : BaseChatUITest() {

    @Test
    fun `an empty conversation the user can post in invites them to write the first message`() {
        setupChatUi(posts = emptyList(), isReplyEnabled = true, postsDataState = PostsDataState.Empty)

        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty)).assertExists()
        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty_secondary)).assertExists()
        composeTestRule.onNodeWithTag(TEST_TAG_CAN_CREATE_REPLY).assertExists()
    }

    @Test
    fun `an empty conversation the user cannot post in does not invite them to write the first message`() {
        setupChatUi(posts = emptyList(), isReplyEnabled = false, postsDataState = PostsDataState.Empty)

        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty)).assertExists()
        composeTestRule.onNodeWithText(context.getString(R.string.metis_post_list_empty_secondary)).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TEST_TAG_CAN_CREATE_REPLY).assertDoesNotExist()
    }
}
