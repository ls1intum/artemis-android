package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SharePickerConversationListUiTest : BaseComposeTest() {

    private val conversations = listOf<Conversation>(
        ChannelChat(id = 1, name = "announcements", isAnnouncementChannel = true),
        ChannelChat(id = 2, name = "old", isArchived = true),
        ChannelChat(id = 3, name = "general"),
        OneToOneChat(id = 4, members = emptyList())
    )

    private val clicked = mutableListOf<Long>()

    private fun show(data: DataState<List<Conversation>> = DataState.Success(conversations), fullConversationId: Long? = null) {
        composeTestRule.setContent {
            var query by remember { mutableStateOf("") }
            SharePickerConversationList(
                modifier = Modifier,
                conversations = data,
                query = query,
                onUpdateQuery = { query = it },
                fullConversationId = fullConversationId,
                onClickRetry = {},
                onClickConversation = { clicked += it.id }
            )
        }
    }

    @Test
    fun `a conversation that takes no share is disabled and says why`() {
        show()

        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(1)).assertIsNotEnabled()
            .assert(hasText("Announcements only"))
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(2)).assertIsNotEnabled()
            .assert(hasText("Archived"))
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(1)).performClick()

        assertEquals(emptyList(), clicked)
    }

    @Test
    fun `a conversation that takes the share can be picked`() {
        show()

        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(3)).assertIsEnabled().assertHasClickAction()
            .performClick()

        assertEquals(listOf(3L), clicked)
    }

    @Test
    fun `a chat without its partner is shown with the fallback name`() {
        show()

        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(4)).assert(hasText("Unnamed conversation"))
    }

    @Test
    fun `a course without conversations says so`() {
        show(DataState.Success(emptyList()))

        composeTestRule.onNodeWithText("This course has no conversations.").assertIsDisplayed()
    }

    @Test
    fun `a full conversation is pointed out`() {
        show(fullConversationId = 3)

        composeTestRule.onNodeWithText(
            "This conversation already holds the most shares. Open it first, or pick another one."
        ).assertIsDisplayed()
    }
}
