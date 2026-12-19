package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.settings

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.overview.ConversationOtherSettings
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

/**
 * Leaving a group chat cannot be undone by the user alone, so it must be confirmed like archiving a channel.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationOtherSettingsUiTest : BaseComposeTest() {

    private var leaveRequestCount = 0

    private val leaveButtonText: String
        get() = context.getString(R.string.conversation_settings_section_other_leave_conversation)

    private val dialogTitle: String
        get() = context.getString(R.string.conversation_settings_dialog_leave_conversation_title)

    @Test
    fun `tapping leave asks for confirmation instead of leaving`() {
        setupUi(GroupChat(id = 1, name = null))

        composeTestRule.onNodeWithText(leaveButtonText).performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(dialogTitle)).assertExists()
        assertEquals(0, leaveRequestCount)
    }

    @Test
    fun `confirming the dialog leaves the conversation once and closes the dialog`() {
        setupUi(GroupChat(id = 1, name = null))

        composeTestRule.onNodeWithText(leaveButtonText).performClick()
        composeTestRule
            .onNode(
                hasAnyAncestor(isDialog()) and hasText(
                    context.getString(R.string.conversation_settings_dialog_leave_conversation_positive)
                )
            )
            .performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(dialogTitle)).assertDoesNotExist()
        assertEquals(1, leaveRequestCount)
    }

    @Test
    fun `cancelling the dialog keeps the user in the conversation and lets them open it again`() {
        setupUi(GroupChat(id = 1, name = null))

        composeTestRule.onNodeWithText(leaveButtonText).performClick()
        composeTestRule
            .onNode(hasAnyAncestor(isDialog()) and hasText(context.getString(android.R.string.cancel)))
            .performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(dialogTitle)).assertDoesNotExist()
        assertEquals(0, leaveRequestCount)

        composeTestRule.onNodeWithText(leaveButtonText).performClick()
        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(dialogTitle)).assertExists()
        assertEquals(0, leaveRequestCount)
    }

    @Test
    fun `channels offer no leave button`() {
        setupUi(ChannelChat(id = 1, hasChannelModerationRights = true))
        composeTestRule.onNodeWithText(leaveButtonText).assertDoesNotExist()
    }

    @Test
    fun `one-to-one chats offer no leave button`() {
        setupUi(OneToOneChat(id = 1))
        composeTestRule.onNodeWithText(leaveButtonText).assertDoesNotExist()
    }

    private fun setupUi(conversation: Conversation) {
        composeTestRule.setContent {
            ConversationOtherSettings(
                modifier = Modifier,
                conversation = conversation,
                onLeaveConversation = { leaveRequestCount++ },
                onToggleChannelArchivation = {},
                onToggleChannelPrivacy = {},
                onDeleteChannel = {}
            )
        }
    }
}
