package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R as R_coreUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationList
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationCollections
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationsOverviewSection
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.tagForConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.tagForConversationMarkAsUnread
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.tagForConversationMarkAsUnreadSwipe
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.tagForConversationOptions
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_PROFILE_PICTURE_UNKNOWN
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationListUiTest : BaseComposeTest() {

    private val markableChannel = ChannelChat(
        id = 1L,
        name = "general",
        lastMessageDate = Instant.fromEpochSeconds(1_000),
        unreadMessagesCount = 0L
    )

    private val itemTag = tagForConversation(markableChannel.id, ConversationsOverviewSection.CHANNELS)

    private val markedAsUnread = mutableListOf<Long>()

    private val opened = mutableListOf<Long>()

    @Test
    fun `test GIVEN the conversationList WHEN always THEN display the saved posts section`() {
        setupUi()

        composeTestRule
            .onNodeWithText(context.getString(R.string.conversation_overview_section_saved_posts))
            .assertExists()
    }

    @Test
    fun `test GIVEN a read conversation WHEN opening its menu THEN mark as unread is offered and calls the action`() {
        setupUi(withChannel(markableChannel))

        composeTestRule.onNodeWithTag(tagForConversationOptions(itemTag)).performClick()
        composeTestRule.onNodeWithTag(tagForConversationMarkAsUnread(itemTag)).assertIsDisplayed().performClick()

        assertEquals(listOf(markableChannel.id), markedAsUnread)
    }

    @Test
    fun `test GIVEN a conversation WHEN reading its menu button aloud THEN it names the conversation`() {
        setupUi(withChannel(markableChannel))

        composeTestRule.onNodeWithTag(tagForConversationOptions(itemTag))
            .assertContentDescriptionEquals("Actions for general")
    }

    @Test
    fun `test GIVEN a conversation with unread messages WHEN opening its menu THEN mark as unread is not offered`() {
        assertMarkAsUnreadNotOffered(markableChannel.copy(unreadMessagesCount = 3L))
    }

    @Test
    fun `test GIVEN a muted conversation WHEN opening its menu THEN mark as unread is not offered`() {
        assertMarkAsUnreadNotOffered(markableChannel.copy(isMuted = true))
    }

    @Test
    fun `test GIVEN a conversation without messages WHEN opening its menu THEN mark as unread is not offered`() {
        assertMarkAsUnreadNotOffered(markableChannel.copy(lastMessageDate = null))
    }

    @Test
    fun `test GIVEN an archived conversation WHEN opening its menu THEN mark as unread is not offered`() {
        val archived = markableChannel.copy(isHidden = true)
        val tag = tagForConversation(archived.id, ConversationsOverviewSection.HIDDEN)
        setupUi(
            ConversationCollections(
                listOf(
                    ConversationCollections.ConversationCollection(
                        section = ConversationsOverviewSection.HIDDEN,
                        conversations = listOf(archived),
                        isExpanded = true
                    )
                )
            )
        )

        composeTestRule.onNodeWithTag(tagForConversationOptions(tag)).performClick()
        composeTestRule.onNodeWithTag(tagForConversationMarkAsUnread(tag)).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN the conversation open beside the list WHEN opening its menu THEN mark as unread is not offered`() {
        setupUi(withChannel(markableChannel), selectedConversationId = markableChannel.id)

        composeTestRule.onNodeWithTag(tagForConversationOptions(itemTag)).performClick()
        composeTestRule.onNodeWithTag(tagForConversationMarkAsUnread(itemTag)).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN a read conversation WHEN long pressing the row THEN the menu with mark as unread opens`() {
        setupUi(withChannel(markableChannel))

        composeTestRule.onNodeWithText("general").performTouchInput { longClick() }

        composeTestRule.onNodeWithTag(tagForConversationMarkAsUnread(itemTag)).assertIsDisplayed()
        assertEquals(emptyList(), opened)
    }

    @Test
    fun `test GIVEN a read conversation WHEN swiping the row to the end THEN it is marked as unread and stays in the list`() {
        setupUi(withChannel(markableChannel))

        composeTestRule.onNodeWithTag(itemTag).performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()

        assertEquals(listOf(markableChannel.id), markedAsUnread)
        assertEquals(emptyList(), opened)
        composeTestRule.onNodeWithText("general").assertIsDisplayed()
        composeTestRule.onNodeWithTag(tagForConversationMarkAsUnreadSwipe(itemTag)).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN a conversation that cannot be marked WHEN swiping the row THEN nothing happens`() {
        val unread = markableChannel.copy(unreadMessagesCount = 2L)
        setupUi(withChannel(unread))

        composeTestRule.onNodeWithTag(itemTag).performTouchInput { swipeRight() }
        composeTestRule.waitForIdle()

        assertEquals(emptyList(), markedAsUnread)
    }

    @Test
    fun `test GIVEN a read conversation at rest THEN no swipe action is drawn and a tap opens it`() {
        setupUi(withChannel(markableChannel))

        composeTestRule.onNodeWithTag(tagForConversationMarkAsUnreadSwipe(itemTag)).assertDoesNotExist()

        composeTestRule.onNodeWithText("general").performClick()

        assertEquals(listOf(markableChannel.id), opened)
        assertEquals(emptyList(), markedAsUnread)
    }

    @Test
    fun `test GIVEN the default font size THEN a row has the usual height`() {
        setupUi(withChannel(markableChannel), fontScale = 1f)

        composeTestRule.onNodeWithTag(itemTag).assertHeightIsEqualTo(48.dp)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `test GIVEN the largest font size WHEN displaying a long name THEN its line is not cut off and ends with an ellipsis`() {
        val name = "a-very-long-channel-name-that-does-not-fit"
        setupUi(withChannel(markableChannel.copy(name = name)), fontScale = 2f)

        val layouts = mutableListOf<TextLayoutResult>()
        val text = composeTestRule.onNodeWithText(name, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
            .fetchSemanticsNode()
        val row = composeTestRule.onNodeWithTag(itemTag).fetchSemanticsNode()

        assertTrue(layouts.single().isLineEllipsized(0))
        assertEquals(layouts.single().multiParagraph.height, text.size.height.toFloat(), 1f)
        assertTrue(text.positionInRoot.y >= row.positionInRoot.y)
        assertTrue(text.positionInRoot.y + text.size.height <= row.positionInRoot.y + row.size.height)
    }

    private fun assertMarkAsUnreadNotOffered(channel: ChannelChat) {
        setupUi(withChannel(channel))

        composeTestRule.onNodeWithTag(tagForConversationOptions(itemTag)).performClick()
        composeTestRule
            .onNodeWithText(context.getString(R.string.conversation_overview_conversation_item_mark_as_favorite))
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(tagForConversationMarkAsUnread(itemTag)).assertDoesNotExist()
    }

    private fun withChannel(channel: ChannelChat) = ConversationCollections(
        listOf(
            ConversationCollections.ConversationCollection(
                section = ConversationsOverviewSection.CHANNELS,
                conversations = listOf(channel),
                isExpanded = true
            )
        )
    )

    @Test
    fun `test GIVEN a direct message without members WHEN displaying the list THEN unknown user and the unknown placeholder are shown`() {
        setupUi(directMessages(OneToOneChat(id = 5)))

        composeTestRule
            .onNodeWithText(context.getString(R_coreUi.string.conversation_unknown_user))
            .assertExists()
        composeTestRule
            .onNodeWithTag(TEST_TAG_PROFILE_PICTURE_UNKNOWN, useUnmergedTree = true)
            .assertExists()
    }

    @Test
    fun `test GIVEN a direct message with only the requesting user WHEN displaying the list THEN unknown user is shown`() {
        setupUi(directMessages(OneToOneChat(id = 6, members = listOf(requestingUser))))

        composeTestRule
            .onNodeWithText(context.getString(R_coreUi.string.conversation_unknown_user))
            .assertExists()
        composeTestRule
            .onNodeWithText(requestingUser.name.orEmpty())
            .assertDoesNotExist()
    }

    @Test
    fun `test GIVEN a direct message with a partner whose name is blank WHEN displaying the list THEN unknown user is shown`() {
        val namelessPartner = ConversationUser(id = 1234, name = "")
        setupUi(directMessages(OneToOneChat(id = 8, members = listOf(requestingUser, namelessPartner))))

        composeTestRule
            .onNodeWithText(context.getString(R_coreUi.string.conversation_unknown_user))
            .assertExists()
    }

    @Test
    fun `test GIVEN a direct message with a partner WHEN displaying the list THEN the partner name is shown`() {
        setupUi(directMessages(OneToOneChat(id = 7, members = listOf(requestingUser, otherUser))))

        composeTestRule
            .onNodeWithText(otherUser.name.orEmpty())
            .assertExists()
        composeTestRule
            .onNodeWithText(context.getString(R_coreUi.string.conversation_unknown_user))
            .assertDoesNotExist()
    }

    @Test
    fun `test GIVEN direct messages without a partner WHEN filtering by a query THEN only chats whose partner matches remain`() {
        val withPartner = OneToOneChat(id = 7, members = listOf(requestingUser, otherUser))
        val collections = directMessages(
            OneToOneChat(id = 5),
            OneToOneChat(id = 6, members = listOf(requestingUser)),
            withPartner
        )

        assertEquals(listOf(withPartner), collections.filtered("other").conversations)
    }

    @Test
    fun `test GIVEN a channel without a section of its own WHEN displaying the list THEN it is a general topic`() {
        setupUi(withChannel(markableChannel))

        composeTestRule.onNodeWithText("General Topics (1)").assertIsDisplayed()
    }

    private val requestingUser = ConversationUser(id = 20, name = "Current user", isRequestingUser = true)

    private val otherUser = ConversationUser(id = 1234, name = "Other user")

    private fun directMessages(vararg chats: OneToOneChat) = ConversationCollections(
        listOf(
            ConversationCollections.ConversationCollection(
                section = ConversationsOverviewSection.DIRECT_MESSAGES,
                conversations = chats.toList(),
                isExpanded = true
            )
        )
    )

    private fun setupUi(
        conversations: ConversationCollections = ConversationCollections(emptyList()),
        selectedConversationId: Long? = null,
        fontScale: Float = 1f
    ) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                ConversationList(
                    modifier = Modifier,
                    conversationCollections = conversations,
                    collapsingContentState = CollapsingContentState(),
                    onToggleSectionExpanded = { _ -> },
                    onNavigateToConversation = { opened += it },
                    onNavigateToSavedPosts = {},
                    onToggleMarkAsFavourite = { _, _ -> },
                    onToggleHidden = { _, _ -> },
                    onToggleMuted = { _, _ -> },
                    onMarkAsUnread = { markedAsUnread += it },
                    trailingContent = {},
                    selectedConversationId = selectedConversationId,
                    listState = rememberLazyListState(),
                )
            }
        }
    }
}
