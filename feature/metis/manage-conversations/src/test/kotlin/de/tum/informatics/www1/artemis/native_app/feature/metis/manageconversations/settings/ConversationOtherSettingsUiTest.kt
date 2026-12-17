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
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/**
 * Leaving a group chat or a channel cannot always be undone by the user alone, so it must be confirmed like archiving
 * a channel. Who may leave follows the rule of the iOS app.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationOtherSettingsUiTest : BaseComposeTest() {

    private var leaveRequestCount = 0

    private val leaveButtonText: String
        get() = context.getString(R.string.conversation_settings_section_other_leave_conversation)

    private val dialogTitle: String
        get() = context.getString(R.string.conversation_settings_dialog_leave_conversation_title)

    private val leaveChannelButtonText: String
        get() = context.getString(R.string.conversation_settings_section_other_leave_channel)

    private val channelDialogTitle: String
        get() = context.getString(R.string.conversation_settings_dialog_leave_channel_title)

    private val archiveButtonText: String
        get() = context.getString(R.string.conversation_settings_section_other_archive_channel)

    private val makePrivateButtonText: String
        get() = context.getString(R.string.conversation_settings_section_channel_toggle_privacy_private)

    @Test
    fun `tapping leave asks for confirmation instead of leaving`() {
        setupUi(GroupChat(id = 1, name = null, isMember = true))

        composeTestRule.onNodeWithText(leaveButtonText).performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(dialogTitle)).assertExists()
        assertEquals(0, leaveRequestCount)
    }

    @Test
    fun `confirming the dialog leaves the conversation once and closes the dialog`() {
        setupUi(GroupChat(id = 1, name = null, isMember = true))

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
        setupUi(GroupChat(id = 1, name = null, isMember = true))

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
    fun `a member of a channel can leave it after confirming`() {
        val channel = ChannelChat(id = 1, name = "general-questions", isMember = true, isPublic = true)
        setupUi(channel)

        composeTestRule.onNodeWithText(leaveChannelButtonText).performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(channelDialogTitle)).assertExists()
        composeTestRule
            .onNode(
                hasAnyAncestor(isDialog()) and hasText(
                    context.getString(R.string.conversation_settings_dialog_leave_channel_message_public, channel.name),
                    substring = true
                )
            )
            .assertExists()
        assertEquals(0, leaveRequestCount)

        composeTestRule
            .onNode(
                hasAnyAncestor(isDialog()) and hasText(
                    context.getString(R.string.conversation_settings_dialog_leave_channel_positive)
                )
            )
            .performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(channelDialogTitle)).assertDoesNotExist()
        assertEquals(1, leaveRequestCount)
    }

    @Test
    fun `cancelling the channel dialog keeps the user in the channel and lets them open it again`() {
        setupUi(ChannelChat(id = 1, name = "general-questions", isMember = true))

        composeTestRule.onNodeWithText(leaveChannelButtonText).performClick()
        composeTestRule
            .onNode(hasAnyAncestor(isDialog()) and hasText(context.getString(android.R.string.cancel)))
            .performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(channelDialogTitle)).assertDoesNotExist()
        assertEquals(0, leaveRequestCount)

        composeTestRule.onNodeWithText(leaveChannelButtonText).performClick()
        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText(channelDialogTitle)).assertExists()
        assertEquals(0, leaveRequestCount)
    }

    @Test
    fun `leaving a private channel warns that only a moderator or instructor can add the user again`() {
        val channel = ChannelChat(id = 1, name = "team-alpha", isMember = true, isPublic = false)
        setupUi(channel)

        composeTestRule.onNodeWithText(leaveChannelButtonText).performClick()

        composeTestRule
            .onNode(
                hasAnyAncestor(isDialog()) and hasText(
                    context.getString(R.string.conversation_settings_dialog_leave_channel_message_private, channel.name),
                    substring = true
                )
            )
            .assertExists()
    }

    @Test
    fun `a channel moderator who did not create the channel can leave it and keeps the moderation buttons`() {
        setupUi(
            ChannelChat(
                id = 1,
                isMember = true,
                hasChannelModerationRights = true,
                isChannelModerator = true
            )
        )

        composeTestRule.onNodeWithText(leaveChannelButtonText).assertExists()
        composeTestRule.onNodeWithText(archiveButtonText).assertExists()
        composeTestRule.onNodeWithText(makePrivateButtonText).assertExists()
    }

    @Test
    fun `an instructor who is not a member of the channel cannot leave it but keeps the moderation buttons`() {
        setupUi(ChannelChat(id = 1, isMember = false, hasChannelModerationRights = true))

        composeTestRule.onNodeWithText(leaveChannelButtonText).assertDoesNotExist()
        composeTestRule.onNodeWithText(archiveButtonText).assertExists()
    }

    @Test
    fun `the creator of a channel cannot leave it but keeps the moderation buttons`() {
        setupUi(
            ChannelChat(
                id = 1,
                isMember = true,
                isCreator = true,
                hasChannelModerationRights = true,
                isChannelModerator = true
            )
        )

        composeTestRule.onNodeWithText(leaveChannelButtonText).assertDoesNotExist()
        composeTestRule.onNodeWithText(archiveButtonText).assertExists()
    }

    @Test
    fun `nobody can leave a course-wide channel, moderators keep the moderation buttons`() {
        setupUi(ChannelChat(id = 1, isMember = true, isCourseWide = true, hasChannelModerationRights = true))

        composeTestRule.onNodeWithText(leaveChannelButtonText).assertDoesNotExist()
        composeTestRule.onNodeWithText(archiveButtonText).assertExists()
    }

    @Test
    fun `a plain member of a course-wide channel sees no other settings at all`() {
        setupUi(ChannelChat(id = 1, isMember = true, isCourseWide = true))

        composeTestRule.onNodeWithText(context.getString(R.string.conversation_settings_section_other)).assertDoesNotExist()
    }

    @Test
    fun `a group chat the user is not a member of offers no leave button`() {
        setupUi(GroupChat(id = 1, name = null, isMember = false))
        composeTestRule.onNodeWithText(leaveButtonText).assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "de")
    fun `the channel leave button and dialog are translated into German`() {
        setupUi(ChannelChat(id = 1, isMember = true))

        assertEquals("Kanal verlassen", leaveChannelButtonText)
        composeTestRule.onNodeWithText("Kanal verlassen").performClick()

        composeTestRule.onNode(hasAnyAncestor(isDialog()) and hasText("Kanal verlassen?")).assertExists()
    }

    @Test
    fun `one-to-one chats offer no leave button`() {
        setupUi(OneToOneChat(id = 1, isMember = true))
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
