package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post

import android.app.Application
import android.content.ClipboardManager
import android.content.Intent
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.BaseChatUITest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.CreatePostStatus
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.TEST_TAG_POST_CONTEXT_BOTTOM_SHEET
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.testTagForMessageLinkCopy
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.testTagForMessageLinkShare
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IBasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

// The sheet holds more actions than the default test screen shows
@Config(qualifiers = "w411dp-h1200dp")
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationShareUiTest : BaseChatUITest() {

    private val serverUrl = "https://artemis.tum.de/"
    private val conversationLink = "https://artemis.tum.de/courses/1/communication?conversationId=2"
    private val simplePostLink = "$conversationLink&focusPostId=1"
    private val publicChannel = ChannelChat(id = 2, name = "general", isPublic = true)

    private val application: Application = ApplicationProvider.getApplicationContext()

    // An unsent post observes its sending state
    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(context)

        modules(module {
            single<CreatePostService> {
                mockk {
                    every { observeCreatePostWorkStatus(any()) } returns flowOf(CreatePostStatus.PENDING)
                }
            }
        })
    }

    private val shareLabel: String get() = context.getString(R.string.post_share)
    private val copyLinkLabel: String get() = context.getString(R.string.post_copy_link)

    // ###################################### VISIBILITY ###########################################

    @Test
    fun `test GIVEN a sent post WHEN long pressing the post THEN Share and Copy link are shown`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl)

        openBottomSheet()

        assertActionVisibility(shareLabel, isVisible = true)
        assertActionVisibility(copyLinkLabel, isVisible = true)
    }

    @Test
    fun `test GIVEN an unsent post WHEN sharing the post THEN only its text is shared and Copy link is not shown`() {
        val post = posts[2].copy(serverPostId = null)
        setupChatUi(posts = listOf(post), serverUrl = serverUrl, isConversationPrivate = false)

        openBottomSheet(post.hashCode().toLong())
        assertActionVisibility(copyLinkLabel, isVisible = false)
        composeTestRule.onNodeWithText(shareLabel).performClick()

        assertEquals("Post content 2", sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `test GIVEN a post marked for deletion WHEN long pressing the post THEN Share and Copy link are not shown`() {
        val post = simplePost(otherUser)
        setupChatUi(
            posts = listOf(post),
            serverUrl = serverUrl,
            isMarkedAsDeleteList = mutableStateListOf<IBasePost>(post)
        )

        openBottomSheet()

        assertActionVisibility(shareLabel, isVisible = false)
        assertActionVisibility(copyLinkLabel, isVisible = false)
    }

    @Test
    fun `test GIVEN a post with blank content WHEN long pressing the post THEN Share is not shown but Copy link is`() {
        setupChatUi(posts = listOf(simplePost(otherUser).copy(content = " ")), serverUrl = serverUrl)

        openBottomSheet()

        assertActionVisibility(shareLabel, isVisible = false)
        assertActionVisibility(copyLinkLabel, isVisible = true)
    }

    @Test
    fun `test GIVEN a pure forward WHEN long pressing the post THEN Share is not shown but Copy link is`() {
        setupChatUi(posts = listOf(posts[1].copy(content = "")), serverUrl = serverUrl)

        openBottomSheet(posts[1].serverPostId!!)

        assertActionVisibility(shareLabel, isVisible = false)
        assertActionVisibility(copyLinkLabel, isVisible = true)
    }

    @Test
    fun `test GIVEN a forward with a comment WHEN sharing the post THEN only the comment and the link are shared`() {
        setupChatUi(posts = listOf(posts[1]), serverUrl = serverUrl, isConversationPrivate = false)

        openBottomSheet(posts[1].serverPostId!!)
        composeTestRule.onNodeWithText(shareLabel).performClick()

        assertEquals(
            "Post content 1\n\n$conversationLink&focusPostId=1",
            sharedIntent().getStringExtra(Intent.EXTRA_TEXT)
        )
    }

    @Test
    fun `test GIVEN a forward with a comment and a deleted source WHEN long pressing the post THEN Share is shown`() {
        setupChatUi(posts = listOf(posts[1]), forwardedPosts = listOf(null), serverUrl = serverUrl)

        openBottomSheet(posts[1].serverPostId!!)

        assertActionVisibility(shareLabel, isVisible = true)
    }

    // ###################################### SHARE ###########################################

    @Test
    fun `test GIVEN a post with a reference WHEN sharing the post THEN the readable text, the post link and the subject are shared`() {
        val post = simplePost(otherUser).copy(content = "Try [programming]Sort(/courses/1/exercises/3)[/programming]")
        setupChatUi(posts = listOf(post), serverUrl = serverUrl, isConversationPrivate = false)

        openBottomSheet()
        composeTestRule.onNodeWithText(shareLabel).performClick()

        val send = sharedIntent()
        assertEquals(
            "Try Sort (https://artemis.tum.de/courses/1/exercises/3)\n\n$simplePostLink",
            send.getStringExtra(Intent.EXTRA_TEXT)
        )
        assertEquals("Title", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `test GIVEN a thread WHEN sharing the context post THEN the post link has the top-level form`() {
        setupThreadUi(
            post = simpleThreadPostWithAnswer(postAuthor = otherUser, answerAuthor = otherUser),
            serverUrl = serverUrl,
            conversationDataState = DataState.Success(publicChannel)
        )

        openBottomSheet()
        composeTestRule.onNodeWithText(shareLabel).performClick()

        val send = sharedIntent()
        assertEquals("$simplePostContent\n\n$simplePostLink", send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("general", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `test GIVEN a thread WHEN sharing an answer THEN the post link has the answer form`() {
        setupThreadUi(
            post = simpleThreadPostWithAnswer(postAuthor = otherUser, answerAuthor = otherUser),
            serverUrl = serverUrl,
            conversationDataState = DataState.Success(publicChannel)
        )

        openBottomSheet(simpleAnswerPostId)
        composeTestRule.onNodeWithText(shareLabel).performClick()

        assertEquals(
            "$simpleAnswerContent\n\n$simplePostLink&openThreadOnFocus=1&messageId=1&focusReplyId=2",
            sharedIntent().getStringExtra(Intent.EXTRA_TEXT)
        )
    }

    @Test
    fun `test GIVEN no server url WHEN sharing a post with references THEN neither a post link nor relative links are shared`() {
        val content = "Try [programming]Sort(/courses/1/exercises/3)[/programming] " +
            "and [notes.pdf](/api/core/files/a/notes.pdf)"
        setupChatUi(
            posts = listOf(simplePost(otherUser).copy(content = content)),
            serverUrl = "",
            isConversationPrivate = false
        )

        openBottomSheet()
        assertActionVisibility(copyLinkLabel, isVisible = false)
        composeTestRule.onNodeWithText(context.getString(R.string.post_links_title)).assertDoesNotExist()
        composeTestRule.onNodeWithText(shareLabel).performClick()

        assertEquals("Try Sort and notes.pdf", sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `test GIVEN no server url WHEN long pressing an answer in a thread THEN Copy link is not shown`() {
        setupThreadUi(
            post = simpleThreadPostWithAnswer(postAuthor = otherUser, answerAuthor = otherUser),
            serverUrl = "",
            conversationDataState = DataState.Success(publicChannel)
        )

        openBottomSheet(simpleAnswerPostId)

        assertActionVisibility(copyLinkLabel, isVisible = false)
    }

    // ###################################### COPY ###########################################

    @Test
    fun `test GIVEN a post WHEN copying its link THEN the post link is copied`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl)

        openBottomSheet()
        composeTestRule.onNodeWithText(copyLinkLabel).performClick()

        assertEquals(simplePostLink, clipboardText())
    }

    @Test
    fun `test GIVEN a post with a reference WHEN copying its text THEN the raw markdown is copied`() {
        val content = "Try [programming]Sort(/courses/1/exercises/3)[/programming]"
        setupChatUi(posts = listOf(simplePost(otherUser).copy(content = content)), serverUrl = serverUrl)

        openBottomSheet()
        composeTestRule.onNodeWithText(context.getString(R.string.post_copy_text)).performClick()

        assertEquals(content, clipboardText())
    }

    // ###################################### LINKS ###########################################

    @Test
    fun `test GIVEN a post with links WHEN long pressing the post THEN its links are listed shortened`() {
        val content = "Read [the guide](https://developer.android.com/guide?x=1) and example.com"
        setupChatUi(posts = listOf(simplePost(otherUser).copy(content = content)), serverUrl = serverUrl)

        openBottomSheet()

        composeTestRule.onNodeWithText("developer.android.com/guide").assertIsDisplayed()
        composeTestRule.onNodeWithText("example.com").assertIsDisplayed()
        composeTestRule.onNodeWithTag(testTagForMessageLinkShare("https://developer.android.com/guide?x=1"))
            .assertIsDisplayed()
        composeTestRule.onNodeWithTag(testTagForMessageLinkCopy("http://example.com")).assertIsDisplayed()
    }

    @Test
    fun `test GIVEN a post with a link WHEN sharing the link THEN the url is shared`() {
        val content = "Read [the guide](https://developer.android.com/guide)"
        setupChatUi(
            posts = listOf(simplePost(otherUser).copy(content = content)),
            serverUrl = serverUrl,
            isConversationPrivate = false
        )

        openBottomSheet()
        composeTestRule.onNodeWithTag(testTagForMessageLinkShare("https://developer.android.com/guide"))
            .performClick()

        val send = sharedIntent()
        assertEquals("https://developer.android.com/guide", send.getStringExtra(Intent.EXTRA_TEXT))
        assertEquals("Title", send.getStringExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `test GIVEN a post with a link WHEN copying the link THEN the url is copied`() {
        val content = "Read [the guide](https://developer.android.com/guide)"
        setupChatUi(posts = listOf(simplePost(otherUser).copy(content = content)), serverUrl = serverUrl)

        openBottomSheet()
        composeTestRule.onNodeWithTag(testTagForMessageLinkCopy("https://developer.android.com/guide"))
            .performClick()

        assertEquals("https://developer.android.com/guide", clipboardText())
    }

    @Test
    fun `test GIVEN a post without links WHEN long pressing the post THEN no link is listed`() {
        setupChatUi(posts = listOf(simplePost(otherUser)), serverUrl = serverUrl)

        openBottomSheet()

        composeTestRule.onNodeWithText(context.getString(R.string.post_links_title)).assertDoesNotExist()
    }

    private fun openBottomSheet(id: Long = simplePostId) {
        composeTestRule.onNodeWithTag(getTestTagForPost(id))
            .performSemanticsAction(SemanticsActions.OnLongClick)

        composeTestRule.onNodeWithTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET)
            .assertIsDisplayed()
    }

    private fun assertActionVisibility(text: String, isVisible: Boolean) {
        val actionNode = composeTestRule.onNodeWithText(text)
        if (isVisible) {
            actionNode.assertExists().assertIsDisplayed()
        } else {
            actionNode.assertDoesNotExist()
        }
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
