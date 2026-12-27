package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.common

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.localizedHumanReadableName
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_PROFILE_PICTURE_INITIALS
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_PROFILE_PICTURE_UNKNOWN
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_USER_PROFILE_DIALOG
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class OneToOneChatWithoutPartnerUiTest : BaseComposeTest() {

    private val nameTag = "conversation_name"

    private val requestingUser = ConversationUser(
        id = 20,
        name = "Current user",
        isRequestingUser = true
    )

    private val otherUser = ConversationUser(
        id = 1234,
        name = "Other user"
    )

    private val chatWithoutMembers = OneToOneChat(id = 5)

    private val chatWithOnlyRequestingUser = OneToOneChat(id = 6, members = listOf(requestingUser))

    private val chatWithPartner = OneToOneChat(id = 7, members = listOf(requestingUser, otherUser))

    @Test
    fun `icon without dialog shows the unknown placeholder for a chat without members`() {
        setupIcon(chatWithoutMembers, showDialogOnClick = false)

        assertOnlyUnknownPlaceholder()
    }

    @Test
    fun `icon with dialog shows the unknown placeholder and no profile dialog for a chat without members`() {
        setupIcon(chatWithoutMembers, showDialogOnClick = true)

        assertOnlyUnknownPlaceholder()
        composeTestRule.onNodeWithTag(TEST_TAG_PROFILE_PICTURE_UNKNOWN, useUnmergedTree = true).performClick()
        composeTestRule.onNodeWithTag(TEST_TAG_USER_PROFILE_DIALOG).assertDoesNotExist()
    }

    @Test
    fun `icon without dialog shows the unknown placeholder for a chat with only the requesting user`() {
        setupIcon(chatWithOnlyRequestingUser, showDialogOnClick = false)

        assertOnlyUnknownPlaceholder()
    }

    @Test
    fun `icon with dialog shows the unknown placeholder and no profile dialog for a chat with only the requesting user`() {
        setupIcon(chatWithOnlyRequestingUser, showDialogOnClick = true)

        assertOnlyUnknownPlaceholder()
        composeTestRule.onNodeWithTag(TEST_TAG_PROFILE_PICTURE_UNKNOWN, useUnmergedTree = true).performClick()
        composeTestRule.onNodeWithTag(TEST_TAG_USER_PROFILE_DIALOG).assertDoesNotExist()
    }

    @Test
    fun `icon without dialog shows the partner initials for a chat with a partner`() {
        setupIcon(chatWithPartner, showDialogOnClick = false)

        assertOnlyPartnerInitials()
    }

    @Test
    fun `icon with dialog shows the partner initials for a chat with a partner`() {
        setupIcon(chatWithPartner, showDialogOnClick = true)

        assertOnlyPartnerInitials()
    }

    @Test
    fun `localized name falls back to unknown user for a chat without members`() {
        setupName(chatWithoutMembers)

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals("Unknown user")
    }

    @Test
    fun `localized name falls back to unknown user for a chat with only the requesting user`() {
        setupName(chatWithOnlyRequestingUser)

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals("Unknown user")
    }

    @Test
    @Config(qualifiers = "de")
    fun `localized name uses the German unknown user fallback`() {
        setupName(chatWithoutMembers)

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals("Unbekannte:r Nutzer:in")
    }

    @Test
    fun `localized name falls back to unknown user for a partner whose name is blank`() {
        setupName(OneToOneChat(id = 8, members = listOf(requestingUser, ConversationUser(id = 1234, name = ""))))

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals("Unknown user")
    }

    @Test
    fun `localized name keeps the partner name for a chat with a partner`() {
        setupName(chatWithPartner)

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals("Other user")
    }

    private fun setupIcon(chat: OneToOneChat, showDialogOnClick: Boolean) {
        composeTestRule.setContent {
            ConversationIcon(
                conversation = chat,
                showDialogOnOneToOneChatClick = showDialogOnClick
            )
        }
    }

    private fun setupName(chat: OneToOneChat) {
        composeTestRule.setContent {
            Text(
                modifier = Modifier.testTag(nameTag),
                text = chat.localizedHumanReadableName()
            )
        }
    }

    private fun assertOnlyUnknownPlaceholder() {
        composeTestRule.onNodeWithTag(TEST_TAG_PROFILE_PICTURE_UNKNOWN, useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag(TEST_TAG_PROFILE_PICTURE_INITIALS, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun assertOnlyPartnerInitials() {
        composeTestRule.onNodeWithTag(TEST_TAG_PROFILE_PICTURE_INITIALS, useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithTag(TEST_TAG_PROFILE_PICTURE_UNKNOWN, useUnmergedTree = true).assertDoesNotExist()
    }
}
