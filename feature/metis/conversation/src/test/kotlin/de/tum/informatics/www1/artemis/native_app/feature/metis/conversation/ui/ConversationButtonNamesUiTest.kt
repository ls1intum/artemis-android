package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.BaseChatUITest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.ConversationDataStatusButton
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisFilter
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The buttons consist of an icon only, so a screen reader needs a name for each of them.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationButtonNamesUiTest : BaseChatUITest() {

    @Test
    fun `the buttons at the top of a conversation have a name`() {
        composeTestRule.setContent {
            ConversationChatListScreen(
                modifier = Modifier,
                courseId = 1,
                conversationId = conversation.id,
                clientId = DataState.Success(clientId),
                query = "",
                filter = MetisFilter.All,
                conversationDataStatus = DataStatus.UpToDate,
                conversationDataState = DataState.Success(conversation),
                onNavigateBack = {},
                onNavigateToSettings = {},
                onUpdateQuery = {},
                onUpdateFilter = {},
                onRequestSoftReload = {},
                onSidebarToggle = {},
                content = {}
            )
        }

        assertButton("Search Messages")
        assertButton("More options")
    }

    @Test
    fun `the connection button names the state`() {
        composeTestRule.setContent {
            Column {
                listOf(DataStatus.Loading, DataStatus.Outdated, DataStatus.UpToDate).forEach { ConversationDataStatusButton(it) {} }
            }
        }

        assertButton("Connection: messages are loading")
        assertButton("Connection: messages may be outdated")
        assertButton("Connection: messages are up to date")
    }

    @Test
    fun `the actions below the first message of a thread have a name`() {
        setupThreadUi(post = posts[0], isAbleToPin = true)

        listOf(
            R.string.post_copy_text,
            R.string.post_forward,
            R.string.post_pin,
            R.string.post_save,
            R.string.post_edit,
            R.string.post_delete
        ).forEach { assertButton(context.getString(it)) }
    }

    private fun assertButton(name: String) {
        composeTestRule.onNodeWithContentDescription(name).assertExists().assertHasClickAction()
    }
}
