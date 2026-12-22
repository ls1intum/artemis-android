package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R as R_coreUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationList
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationCollections
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.model.ConversationsOverviewSection
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.TEST_TAG_PROFILE_PICTURE_UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationListUiTest : BaseComposeTest() {

    @Test
    fun `test GIVEN the conversationList WHEN always THEN display the saved posts section`() {
        setupUi()

        composeTestRule
            .onNodeWithText(context.getString(R.string.conversation_overview_section_saved_posts))
            .assertExists()
    }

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
        conversations: ConversationCollections = ConversationCollections(emptyList())
    ) {
        composeTestRule.setContent {
            ConversationList(
                modifier = Modifier,
                conversationCollections = conversations,
                collapsingContentState = CollapsingContentState(),
                onToggleSectionExpanded = { _ -> },
                onNavigateToConversation = {},
                onNavigateToSavedPosts = {},
                onToggleMarkAsFavourite = { _, _ -> },
                onToggleHidden = { _, _ -> },
                onToggleMuted = { _, _ -> },
                trailingContent = {},
                selectedConversationId = null,
                listState = rememberLazyListState(),
            )
        }
    }
}