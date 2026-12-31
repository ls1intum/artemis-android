package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.R as UiR
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_PRIVATE_SHARE_DIALOG
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.BaseChatUITest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.TEST_TAG_POST_CONTEXT_BOTTOM_SHEET
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.testTagForMessageLinkCopy
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.testTagForMessageLinkShare
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.isPrivate
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

// The sheet holds more actions than the default test screen shows
@Config(qualifiers = "w411dp-h1200dp")
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationPrivateShareUiTest : BaseChatUITest() {

    private val serverUrl = "https://artemis.tum.de/"
    private val simplePostLink = "https://artemis.tum.de/courses/1/communication?conversationId=2&focusPostId=1"
    private val guideUrl = "https://developer.android.com/guide"

    private val application: Application = ApplicationProvider.getApplicationContext()

    private val shareLabel: String get() = context.getString(R.string.post_share)

    // ###################################### PRIVACY RULE ###########################################

    @Test
    fun `test GIVEN direct messages, group chats and non-public channels THEN they are private`() {
        assertTrue(conversation.isPrivate)
        assertTrue(GroupChat(id = 3).isPrivate)
        assertTrue(ChannelChat(id = 4, isPublic = false).isPrivate)
        assertTrue(ChannelChat(id = 5, isPublic = false, isCourseWide = true).isPrivate)
    }

    @Test
    fun `test GIVEN public channels of every kind THEN they are not private`() {
        assertFalse(ChannelChat(id = 4, isPublic = true).isPrivate)
        assertFalse(ChannelChat(id = 5, isPublic = true, isCourseWide = true).isPrivate)
        assertFalse(ChannelChat(id = 6, isPublic = true, isCourseWide = true, isAnnouncementChannel = true).isPrivate)
        assertFalse(ChannelChat(id = 7, isPublic = true, isCourseWide = true, subTypeReferenceId = 12).isPrivate)
    }

    // ###################################### DIALOG ###########################################

    @Test
    fun `test GIVEN a direct message WHEN sharing a post THEN the dialog outlives the sheet and its Share opens the chooser`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl, isConversationPrivate = true)

        shareFromBottomSheet()

        composeTestRule.onNodeWithTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        assertNoActivityStarted()

        dialogButton(shareLabel).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        val send = sharedIntent()
        assertEquals("$simplePostContent\n\n$simplePostLink", send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Title", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `test GIVEN an open dialog WHEN the post leaves the list THEN the dialog stays and shares the captured text`() {
        val posts = mutableStateOf(listOf(simplePost(otherUser)))
        setupChatUi(posts = posts.value, postsState = posts, serverUrl = serverUrl, isConversationPrivate = true)

        shareFromBottomSheet()
        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        posts.value = emptyList()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(getTestTagForPost(simplePostId)).assertDoesNotExist()
        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        dialogButton(shareLabel).performClick()
        assertEquals("$simplePostContent\n\n$simplePostLink", sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `test GIVEN an open dialog WHEN the post is replaced by an update THEN the dialog stays and shares the captured text`() {
        val posts = mutableStateOf(listOf(simplePost(otherUser)))
        setupChatUi(posts = posts.value, postsState = posts, serverUrl = serverUrl, isConversationPrivate = true)

        shareFromBottomSheet()
        posts.value = listOf(simplePost(otherUser).copy(content = "Edited content"))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        dialogButton(shareLabel).performClick()
        assertEquals("$simplePostContent\n\n$simplePostLink", sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `test GIVEN a direct message WHEN cancelling the dialog THEN nothing is shared`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl, isConversationPrivate = true)

        shareFromBottomSheet()
        dialogButton(context.getString(UiR.string.share_dialog_cancel)).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        assertNoActivityStarted()
    }

    @Test
    fun `test GIVEN a chat whose conversation is not loaded WHEN sharing a post THEN the dialog is shown`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl, isConversationPrivate = null)

        shareFromBottomSheet()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        assertNoActivityStarted()
    }

    @Test
    fun `test GIVEN a public chat WHEN sharing a post THEN the chooser opens without the dialog`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl, isConversationPrivate = false)

        shareFromBottomSheet()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        sharedIntent()
    }

    @Test
    fun `test GIVEN a group chat WHEN sharing a post THEN the dialog is shown`() {
        assertThreadShareShowsDialog(DataState.Success(GroupChat(id = 2, name = "Team")), isShown = true)
    }

    @Test
    fun `test GIVEN a private channel WHEN sharing a post THEN the dialog is shown`() {
        assertThreadShareShowsDialog(DataState.Success(ChannelChat(id = 2, isPublic = false)), isShown = true)
    }

    @Test
    fun `test GIVEN a course-wide channel that is not public WHEN sharing a post THEN the dialog is shown`() {
        assertThreadShareShowsDialog(
            DataState.Success(ChannelChat(id = 2, isPublic = false, isCourseWide = true)),
            isShown = true
        )
    }

    @Test
    fun `test GIVEN a public course-wide channel WHEN sharing a post THEN the dialog is not shown`() {
        assertThreadShareShowsDialog(
            DataState.Success(ChannelChat(id = 2, isPublic = true, isCourseWide = true)),
            isShown = false
        )
    }

    @Test
    fun `test GIVEN a thread whose conversation is not loaded WHEN confirming the share THEN the fallback subject is used`() {
        assertThreadShareShowsDialog(DataState.Loading(), isShown = true)

        dialogButton(shareLabel).performClick()

        assertEquals(
            context.getString(R.string.conversation_name_fallback),
            sharedIntent().getStringExtra(Intent.EXTRA_SUBJECT)
        )
    }

    @Test
    fun `test GIVEN a direct message thread WHEN sharing an answer THEN the dialog is shown and the answer is shared`() {
        setupThreadUi(
            post = simpleThreadPostWithAnswer(postAuthor = otherUser, answerAuthor = otherUser),
            serverUrl = serverUrl
        )

        shareFromBottomSheet(simpleAnswerPostId)
        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        assertNoActivityStarted()
        dialogButton(shareLabel).performClick()

        val send = sharedIntent()
        assertEquals(
            "$simpleAnswerContent\n\n$simplePostLink&openThreadOnFocus=1&messageId=1&focusReplyId=2",
            send.getStringExtra(Intent.EXTRA_TEXT)
        )
        assertEquals(otherUser.name, send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    // ###################################### LINKS AND COPY ###########################################

    @Test
    fun `test GIVEN a direct message WHEN sharing a link of the message THEN the dialog is shown`() {
        setupChatUi(
            posts = listOf(simplePost(otherUser).copy(content = "Read [the guide]($guideUrl)")),
            serverUrl = serverUrl,
            isConversationPrivate = true
        )

        openBottomSheet()
        composeTestRule.onNodeWithTag(testTagForMessageLinkShare(guideUrl)).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        assertNoActivityStarted()
        dialogButton(shareLabel).performClick()
        assertEquals(guideUrl, sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `test GIVEN a direct message WHEN copying the post link THEN no dialog is shown`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl, isConversationPrivate = true)

        openBottomSheet()
        composeTestRule.onNodeWithText(context.getString(R.string.post_copy_link)).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        assertEquals(simplePostLink, clipboardText())
    }

    @Test
    fun `test GIVEN a direct message WHEN copying a link of the message THEN no dialog is shown`() {
        setupChatUi(
            posts = listOf(simplePost(otherUser).copy(content = "Read [the guide]($guideUrl)")),
            serverUrl = serverUrl,
            isConversationPrivate = true
        )

        openBottomSheet()
        composeTestRule.onNodeWithTag(testTagForMessageLinkCopy(guideUrl)).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        assertEquals(guideUrl, clipboardText())
    }

    private fun assertThreadShareShowsDialog(conversationDataState: DataState<Conversation>, isShown: Boolean) {
        setupThreadUi(
            post = simpleThreadPostWithAnswer(postAuthor = otherUser, answerAuthor = otherUser),
            serverUrl = serverUrl,
            conversationDataState = conversationDataState
        )

        shareFromBottomSheet()

        val dialog = composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG)
        if (isShown) {
            dialog.assertIsDisplayed()
            assertNoActivityStarted()
        } else {
            dialog.assertDoesNotExist()
            sharedIntent()
        }
    }

    private fun openBottomSheet(id: Long = simplePostId) {
        composeTestRule.onNodeWithTag(getTestTagForPost(id))
            .performSemanticsAction(SemanticsActions.OnLongClick)

        composeTestRule.onNodeWithTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET)
            .assertIsDisplayed()
    }

    private fun shareFromBottomSheet(id: Long = simplePostId) {
        openBottomSheet(id)
        composeTestRule.onNodeWithText(shareLabel).performClick()
    }

    private fun dialogButton(text: String): SemanticsNodeInteraction =
        composeTestRule.onNode(hasText(text) and hasAnyAncestor(hasTestTag(TEST_TAG_PRIVATE_SHARE_DIALOG)))

    private fun assertNoActivityStarted() {
        composeTestRule.waitForIdle()
        assertNull(shadowOf(application).nextStartedActivity)
    }

    private fun sharedIntent(): Intent {
        composeTestRule.waitForIdle()
        val chooser = shadowOf(application).nextStartedActivity
        assertNotNull("No activity was started", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        return IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
    }

    private fun clipboardText(): String {
        composeTestRule.waitForIdle()
        val clipboardManager = application.getSystemService(ClipboardManager::class.java)
        return clipboardManager.primaryClip!!.getItemAt(0).text.toString()
    }
}
