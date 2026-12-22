package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import android.app.Application
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.TEST_TAG_PRIVATE_SHARE_DIALOG
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisFilter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationLinkShareUiTest : BaseComposeTest() {

    private val serverUrl = "https://artemis.tum.de/"

    private val conversationLink = "https://artemis.tum.de/courses/1/communication?conversationId=2"

    private val application: Application = ApplicationProvider.getApplicationContext()

    private val shareLinkLabel: String get() = context.getString(R.string.conversation_share_link)

    private val dialogShareLabel: String get() = context.getString(R.string.private_share_dialog_confirm)

    private val dialogCancelLabel: String get() = context.getString(R.string.private_share_dialog_cancel)

    private val requestingUser = ConversationUser(id = 1, name = "Current User", isRequestingUser = true)

    private val partner = ConversationUser(id = 3, name = "Ada Lovelace")

    @Test
    fun `test GIVEN a public channel WHEN sharing its link THEN the channel name and link are shared without a dialog`() {
        setupUi(DataState.Success(ChannelChat(id = 2, name = "general", isPublic = true)))

        shareFromMenu()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        assertSharedText("#general\n\n$conversationLink")
    }

    @Test
    fun `test GIVEN a private channel WHEN sharing its link THEN the dialog outlives the menu and its Share opens the chooser`() {
        setupUi(DataState.Success(ChannelChat(id = 2, name = "tutors", isPublic = false)))

        shareFromMenu()

        assertNoActivityStarted()
        composeTestRule.onNodeWithText(shareLinkLabel).assertDoesNotExist()
        dialogButton(dialogShareLabel).performClick()

        assertSharedText("#tutors\n\n$conversationLink")
    }

    @Test
    fun `test GIVEN a direct message WHEN sharing its link THEN the partner name and link are shared after the dialog`() {
        setupUi(DataState.Success(OneToOneChat(id = 2, members = listOf(requestingUser, partner))))

        shareFromMenu()
        assertNoActivityStarted()
        dialogButton(dialogShareLabel).performClick()

        assertSharedText("Ada Lovelace\n\n$conversationLink")
    }

    @Test
    fun `test GIVEN a group chat WHEN sharing its link THEN its name and link are shared after the dialog`() {
        setupUi(DataState.Success(GroupChat(id = 2, name = "Study group", members = listOf(requestingUser, partner))))

        shareFromMenu()
        assertNoActivityStarted()
        dialogButton(dialogShareLabel).performClick()

        assertSharedText("Study group\n\n$conversationLink")
    }

    @Test
    fun `test GIVEN a private conversation WHEN cancelling the dialog THEN nothing is shared`() {
        setupUi(DataState.Success(OneToOneChat(id = 2, members = listOf(requestingUser, partner))))

        shareFromMenu()
        dialogButton(dialogCancelLabel).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        assertNoActivityStarted()
    }

    @Test
    fun `test GIVEN a channel with a blank name WHEN sharing its link THEN only the link is shared`() {
        setupUi(DataState.Success(ChannelChat(id = 2, name = "", isPublic = true)))

        shareFromMenu()

        assertSharedText(conversationLink)
    }

    @Test
    fun `test GIVEN the conversation is loading WHEN opening the menu THEN there is no share item`() {
        setupUi(DataState.Loading())

        composeTestRule.onNodeWithTag(TEST_TAG_CONVERSATION_MORE_BUTTON).performClick()

        composeTestRule.onNodeWithText(shareLinkLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN no server url yet WHEN opening the menu THEN there is no share item`() {
        setupUi(DataState.Success(ChannelChat(id = 2, name = "general", isPublic = true)), serverUrl = "")

        composeTestRule.onNodeWithTag(TEST_TAG_CONVERSATION_MORE_BUTTON).performClick()

        composeTestRule.onNodeWithText(context.getString(R.string.conversation_details_title)).assertExists()
        composeTestRule.onNodeWithText(shareLinkLabel).assertDoesNotExist()
    }

    private fun setupUi(conversationDataState: DataState<Conversation>, serverUrl: String = this.serverUrl) {
        val provider = object : ArtemisContextProvider {
            override val stateFlow = MutableStateFlow<ArtemisContext>(
                ArtemisContextImpl.LoggedIn(serverUrl, "token", "user")
            )

            override fun setCourseId(courseId: Long) {}

            override fun clearCourseId() {}
        }

        composeTestRule.setContent {
            CompositionLocalProvider(LocalArtemisContextProvider provides provider) {
                ConversationChatListScreen(
                    modifier = Modifier.fillMaxSize(),
                    courseId = 1,
                    conversationId = 2,
                    clientId = DataState.Success(1),
                    query = "",
                    filter = MetisFilter.All,
                    conversationDataStatus = DataStatus.UpToDate,
                    conversationDataState = conversationDataState,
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

    private fun shareFromMenu() {
        composeTestRule.onNodeWithTag(TEST_TAG_CONVERSATION_MORE_BUTTON).performClick()
        composeTestRule.onNodeWithText(shareLinkLabel).performClick()
    }

    private fun dialogButton(text: String): SemanticsNodeInteraction =
        composeTestRule.onNode(hasText(text) and hasAnyAncestor(hasTestTag(TEST_TAG_PRIVATE_SHARE_DIALOG)))

    private fun assertNoActivityStarted() {
        composeTestRule.waitForIdle()
        assertNull(shadowOf(application).nextStartedActivity)
    }

    private fun assertSharedText(expectedText: String) {
        composeTestRule.waitForIdle()
        val chooser = shadowOf(application).nextStartedActivity
        assertNotNull("No activity was started", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val sharedIntent = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, sharedIntent.action)
        assertEquals("text/plain", sharedIntent.type)
        assertEquals(expectedText, sharedIntent.getStringExtra(Intent.EXTRA_TEXT))
        assertFalse(sharedIntent.hasExtra(Intent.EXTRA_SUBJECT))
    }
}
