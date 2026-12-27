package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.CreatePostStatus
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.TEST_TAG_SWIPE_TO_REPLY_INDICATOR
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.getTestTagForPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.TEST_TAG_POST_CONTEXT_BOTTOM_SHEET
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.TEST_TAG_MARKDOWN_TEXTFIELD
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IStandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationSwipeToReplyUITest : BaseChatUITest() {

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        modules(module {
            // Unsent posts observe their creation work.
            single<CreatePostService> {
                mockk {
                    every { observeCreatePostWorkStatus(any()) } returns flowOf(CreatePostStatus.PENDING)
                }
            }
        })
    }

    // A post without reactions, answers or forwarded messages, so gestures start on its text.
    private val plainPost: PostPojo = posts[2]

    private val swipedPostIds = mutableListOf<StandalonePostId>()
    private val clickedPostIds = mutableListOf<StandalonePostId>()

    private fun setupSwipeableChat(
        posts: List<IStandalonePost> = listOf(plainPost),
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        listState: LazyListState? = null,
    ) {
        setupChatUi(
            posts = posts,
            onClickViewPost = { clickedPostIds += it },
            onSwipeToReply = { swipedPostIds += it },
            layoutDirection = layoutDirection,
            listState = listState,
        )
    }

    private fun postText(content: String = plainPost.content): SemanticsNodeInteraction =
        composeTestRule.onNodeWithText(content, useUnmergedTree = true)

    private fun postCard(): SemanticsNodeInteraction =
        composeTestRule.onNodeWithTag(getTestTagForPost(plainPost.serverPostId!!))

    private fun TouchInjectionScope.moveHorizontallyBy(distanceDp: Float) {
        moveBy(Offset(distanceDp.dp.toPx(), 0f))
    }

    private fun swipeHorizontally(distanceDp: Float) {
        postText().performTouchInput {
            down(center)
            moveHorizontallyBy(distanceDp)
            up()
        }
        composeTestRule.waitForIdle()
    }

    // ################################## CHAT LIST ##################################

    @Test
    fun `test GIVEN a sent post WHEN swiping left past the threshold THEN the thread is opened for replying`() {
        setupSwipeableChat()

        swipeHorizontally(-120f)

        assertEquals(listOf(plainPost.standalonePostId), swipedPostIds)
        assertEquals(emptyList<StandalonePostId>(), clickedPostIds)
    }

    @Test
    fun `test GIVEN a sent post WHEN swiping left in several steps past the threshold THEN the thread is opened for replying`() {
        setupSwipeableChat()

        postText().performTouchInput {
            down(center)
            repeat(6) { moveHorizontallyBy(-20f) }
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf(plainPost.standalonePostId), swipedPostIds)
    }

    @Test
    fun `test GIVEN a sent post WHEN swiping left below the threshold THEN nothing happens`() {
        setupSwipeableChat()

        swipeHorizontally(-50f)

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
        assertEquals(emptyList<StandalonePostId>(), clickedPostIds)
    }

    @Test
    fun `test GIVEN a sent post WHEN swiping right THEN nothing happens`() {
        setupSwipeableChat()

        swipeHorizontally(120f)

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN a sent post WHEN moving right first and then left THEN only the displacement from touch down counts`() {
        setupSwipeableChat()

        postText().performTouchInput {
            down(center)
            moveHorizontallyBy(60f)
            moveHorizontallyBy(-90f)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN an armed swipe WHEN moving back below the threshold before releasing THEN nothing happens`() {
        setupSwipeableChat()

        postText().performTouchInput {
            down(center)
            moveHorizontallyBy(-100f)
            moveHorizontallyBy(60f)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN an armed swipe WHEN the gesture is cancelled THEN nothing happens`() {
        setupSwipeableChat()

        postText().performTouchInput {
            down(center)
            moveHorizontallyBy(-100f)
            cancel()
        }
        composeTestRule.waitForIdle()

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN an armed swipe WHEN a second finger touches down THEN nothing happens`() {
        setupSwipeableChat()

        postText().performTouchInput {
            down(0, center)
            moveBy(0, Offset(-100.dp.toPx(), 0f))
            down(1, centerLeft)
            up(1)
            up(0)
        }
        composeTestRule.waitForIdle()

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN a post that is not sent yet WHEN swiping left THEN nothing happens`() {
        val unsentPost = plainPost.copy(serverPostId = null)
        setupSwipeableChat(posts = listOf(unsentPost))

        swipeHorizontally(-120f)

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN a sent post WHEN swiping twice in a row THEN the thread is opened twice`() {
        setupSwipeableChat()

        postText().performTouchInput {
            down(center)
            moveHorizontallyBy(-120f)
            up()
            down(center)
            moveHorizontallyBy(-120f)
            up()
        }
        composeTestRule.waitForIdle()

        assertEquals(listOf(plainPost.standalonePostId, plainPost.standalonePostId), swipedPostIds)
    }

    @Test
    fun `test GIVEN a sent post WHEN tapping it THEN the thread is opened without swipe`() {
        setupSwipeableChat()

        postText().performTouchInput { click() }
        composeTestRule.waitForIdle()

        assertEquals(listOf(plainPost.standalonePostId), clickedPostIds)
        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN a sent post WHEN long pressing it THEN the context bottom sheet is shown`() {
        setupSwipeableChat()

        // The post card, not its text: the text is a TextView whose own long press listener Robolectric does not run.
        postCard().performTouchInput { longClick() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET).assertExists()
        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN a long press WHEN dragging left afterwards THEN the thread is not opened`() {
        setupSwipeableChat()

        postCard().performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            moveHorizontallyBy(-120f)
            up()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET).assertExists()
        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN a long chat WHEN dragging mostly vertically on a post THEN the list scrolls and nothing is opened`() {
        val manyPosts = (0 until 40).map { index ->
            plainPost.copy(
                clientPostId = "client-id-many-$index",
                serverPostId = 1000L + index,
                content = "Many post $index"
            )
        }
        val listState = LazyListState()
        setupSwipeableChat(posts = manyPosts, listState = listState)
        val initialPosition = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset

        postText(manyPosts[0].content).performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(-6.dp.toPx(), 30.dp.toPx())) }
            up()
        }
        composeTestRule.waitForIdle()

        assertNotEquals(initialPosition, listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
        assertEquals(emptyList<StandalonePostId>(), clickedPostIds)
    }

    @Test
    fun `test GIVEN a held swipe WHEN it is released below the threshold THEN the indicator appears and disappears again`() {
        setupSwipeableChat()

        postText().performTouchInput {
            down(center)
            moveHorizontallyBy(-60f)
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(TEST_TAG_SWIPE_TO_REPLY_INDICATOR, useUnmergedTree = true).assertExists()

        postText().performTouchInput { up() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(TEST_TAG_SWIPE_TO_REPLY_INDICATOR, useUnmergedTree = true).assertDoesNotExist()
        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    @Test
    fun `test GIVEN a right to left layout WHEN swiping right past the threshold THEN the thread is opened for replying`() {
        setupSwipeableChat(layoutDirection = LayoutDirection.Rtl)

        swipeHorizontally(120f)

        assertEquals(listOf(plainPost.standalonePostId), swipedPostIds)
    }

    @Test
    fun `test GIVEN a right to left layout WHEN swiping left THEN nothing happens`() {
        setupSwipeableChat(layoutDirection = LayoutDirection.Rtl)

        swipeHorizontally(-120f)

        assertEquals(emptyList<StandalonePostId>(), swipedPostIds)
    }

    // ################################## THREAD ##################################

    @Test
    fun `test GIVEN the thread view WHEN dragging the post horizontally THEN no swipe to reply indicator appears`() {
        setupThreadUi(plainPost)

        postText().performTouchInput {
            down(center)
            moveHorizontallyBy(-100f)
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_SWIPE_TO_REPLY_INDICATOR, useUnmergedTree = true).assertDoesNotExist()
        postText().performTouchInput { up() }
    }

    @Test
    fun `test GIVEN a reply focus request WHEN the thread opens THEN the reply field is focused once`() {
        var focusedCount = 0
        var requestReplyFocus by mutableStateOf(true)
        setupThreadUi(
            post = plainPost,
            requestReplyFocus = { requestReplyFocus },
            onReplyFocused = {
                focusedCount++
                requestReplyFocus = false
            }
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_MARKDOWN_TEXTFIELD).assertIsFocused()
        assertEquals(1, focusedCount)
    }

    @Test
    fun `test GIVEN no reply focus request WHEN the thread opens THEN the reply field is not focused`() {
        var focusedCount = 0
        setupThreadUi(
            post = plainPost,
            onReplyFocused = { focusedCount++ }
        )
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_MARKDOWN_TEXTFIELD).assertIsNotFocused()
        assertEquals(0, focusedCount)
    }

    @Test
    fun `test GIVEN a reply focus request WHEN the post loads later THEN the reply field is focused after loading`() {
        var focusedCount = 0
        var postDataState: DataState<IStandalonePost> by mutableStateOf(DataState.Loading())
        var requestReplyFocus by mutableStateOf(true)
        setupThreadUi(
            post = plainPost,
            postDataState = { postDataState },
            requestReplyFocus = { requestReplyFocus },
            onReplyFocused = {
                focusedCount++
                requestReplyFocus = false
            }
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag(TEST_TAG_MARKDOWN_TEXTFIELD).assertDoesNotExist()
        assertEquals(0, focusedCount)

        postDataState = DataState.Success(plainPost)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(TEST_TAG_MARKDOWN_TEXTFIELD).assertIsFocused()
        assertEquals(1, focusedCount)
    }

    @Test
    fun `test GIVEN a consumed reply focus request WHEN the editor is shown again THEN it is not focused again`() {
        var focusedCount = 0
        var postDataState: DataState<IStandalonePost> by mutableStateOf(DataState.Success(plainPost))
        var requestReplyFocus by mutableStateOf(true)
        setupThreadUi(
            post = plainPost,
            postDataState = { postDataState },
            requestReplyFocus = { requestReplyFocus },
            onReplyFocused = {
                focusedCount++
                requestReplyFocus = false
            }
        )
        composeTestRule.waitForIdle()
        assertEquals(1, focusedCount)

        postDataState = DataState.Loading()
        composeTestRule.waitForIdle()
        postDataState = DataState.Success(plainPost)
        composeTestRule.waitForIdle()

        assertEquals(1, focusedCount)
    }
}
