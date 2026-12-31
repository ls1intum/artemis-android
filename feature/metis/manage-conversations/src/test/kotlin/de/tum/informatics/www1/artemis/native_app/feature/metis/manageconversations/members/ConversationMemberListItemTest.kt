package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.members

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.ConversationMemberListItem
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.getUserOptionsTestTag
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationMemberListItemTest : BaseComposeTest() {

    @Test
    fun `the button for the actions names the member and is large enough`() {
        composeTestRule.setContent {
            ConversationMemberListItem(
                modifier = Modifier,
                member = ConversationUser(id = 1, username = "ada", name = "Ada", firstName = "Ada"),
                clientUsername = "user",
                conversation = ChannelChat(id = 2, name = "general"),
                onRequestKickMember = {},
                onRequestGrantModerationPermission = {},
                onRequestRevokeModerationPermission = {}
            )
        }

        composeTestRule.onNodeWithTag(getUserOptionsTestTag("ada"))
            .assertContentDescriptionEquals("Actions for Ada")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }
}
