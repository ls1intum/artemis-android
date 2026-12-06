package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.BaseChatUITest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.post.TEST_TAG_FORWARDED_POST_COLUMN
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.util.rememberDerivedConversationName
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisFilter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_PROFILE_PICTURE_UNKNOWN
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.R as ConversationSharedR

/**
 * Title consumers must not crash and must show a localized "unknown user" for a one-to-one chat
 * whose partner is missing, while chats with a partner keep showing the partner's name.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class OneToOneChatWithoutPartnerTitleUiTest : BaseChatUITest() {

    private val nameTag = "derived_conversation_name"

    private val unknownUser = "Unknown user"

    private val chatWithoutMembers = OneToOneChat(id = 5)

    private val chatWithOnlyRequestingUser = OneToOneChat(
        id = 6,
        members = listOf(
            ConversationUser(id = clientId, name = "Current user", isRequestingUser = true)
        )
    )

    @Test
    fun `derived conversation name shows unknown user for a chat without members`() {
        setupDerivedName(DataState.Success(chatWithoutMembers))

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals(unknownUser)
    }

    @Test
    fun `derived conversation name shows unknown user for a chat with only the requesting user`() {
        setupDerivedName(DataState.Success(chatWithOnlyRequestingUser))

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals(unknownUser)
    }

    @Test
    fun `derived conversation name shows unknown user for a partner whose name is blank`() {
        val chatWithNamelessPartner = OneToOneChat(
            id = 8,
            members = listOf(
                ConversationUser(id = clientId, name = "Current user", isRequestingUser = true),
                ConversationUser(id = 1234, name = null, firstName = "", lastName = "")
            )
        )
        setupDerivedName(DataState.Success(chatWithNamelessPartner))

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals(unknownUser)
    }

    @Test
    fun `derived conversation name keeps the partner name for a chat with a partner`() {
        setupDerivedName(DataState.Success(conversation))

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals("Other user")
    }

    @Test
    fun `derived conversation name keeps the generic fallback while loading`() {
        setupDerivedName(DataState.Loading())

        composeTestRule.onNodeWithTag(nameTag).assertTextEquals("Conversation")
    }

    @Test
    fun `chat screen title shows unknown user and the unknown placeholder for a chat without members`() {
        setupChatScreen(chatWithoutMembers)

        composeTestRule.onNodeWithText(unknownUser).assertExists()
        composeTestRule.onNodeWithTag(TEST_TAG_PROFILE_PICTURE_UNKNOWN, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `chat screen title shows unknown user for a chat with only the requesting user`() {
        setupChatScreen(chatWithOnlyRequestingUser)

        composeTestRule.onNodeWithText(unknownUser).assertExists()
        composeTestRule.onNodeWithText("Current user").assertDoesNotExist()
    }

    @Test
    fun `chat screen title keeps the partner name for a chat with a partner`() {
        setupChatScreen(conversation)

        composeTestRule.onNodeWithText("Other user").assertExists()
        composeTestRule.onNodeWithText(unknownUser).assertDoesNotExist()
    }

    @Test
    fun `forwarded message header from a chat without members shows a direct message`() {
        assertForwardedFromDirectMessage(chatWithoutMembers)
    }

    @Test
    fun `forwarded message header from a chat with only the requesting user shows a direct message`() {
        assertForwardedFromDirectMessage(chatWithOnlyRequestingUser)
    }

    @Test
    fun `forwarded message header from a chat with a partner shows a direct message`() {
        assertForwardedFromDirectMessage(conversation)
    }

    private fun assertForwardedFromDirectMessage(sourceConversation: OneToOneChat) {
        val forwardedPost = StandalonePost(
            id = 10101,
            content = "Post content forwarded",
            conversation = sourceConversation
        )
        setupChatUi(posts, forwardedPosts = listOf(forwardedPost))

        composeTestRule.onNodeWithTag(TEST_TAG_FORWARDED_POST_COLUMN, useUnmergedTree = true).assertExists()
        composeTestRule
            .onNodeWithText(
                context.getString(ConversationSharedR.string.post_forwarded_from_a_direct_message),
                useUnmergedTree = true
            )
            .assertExists()
    }

    private fun setupDerivedName(conversationDataState: DataState<Conversation>) {
        composeTestRule.setContent {
            val name by rememberDerivedConversationName(conversationDataState)
            Text(modifier = Modifier.testTag(nameTag), text = name)
        }
    }

    private fun setupChatScreen(chat: OneToOneChat) {
        composeTestRule.setContent {
            ConversationChatListScreen(
                modifier = Modifier,
                courseId = 1,
                conversationId = chat.id,
                clientId = DataState.Success(clientId),
                query = "",
                filter = MetisFilter.All,
                conversationDataStatus = DataStatus.UpToDate,
                conversationDataState = DataState.Success(chat),
                onNavigateBack = {},
                onNavigateToSettings = {},
                onUpdateQuery = {},
                onUpdateFilter = {},
                onRequestSoftReload = {},
                onSidebarToggle = {},
                content = {}
            )
        }
    }
}
