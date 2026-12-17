package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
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
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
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

    private fun setupUi(
        conversations: ConversationCollections = ConversationCollections(emptyList()),
        selectedConversationId: Long? = null
    ) {
        composeTestRule.setContent {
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
