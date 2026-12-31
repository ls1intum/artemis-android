package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ServerFile
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_COPYRIGHT_SHARE_CHECKBOX
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_COPYRIGHT_SHARE_DIALOG
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_PRIVATE_SHARE_DIALOG
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.BaseChatUITest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.MessageFile
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.TEST_TAG_POST_CONTEXT_BOTTOM_SHEET
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.testTagForMessageFileShare
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.MessageShare
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.rememberMessageShare
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

// The sheet holds more actions than the default test screen shows
@Config(qualifiers = "w411dp-h1200dp")
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationFileShareUiTest : BaseChatUITest() {

    private val application: Application = ApplicationProvider.getApplicationContext()
    private val content = byteArrayOf(1, 2, 3, 4)
    private val uploads = "/api/core/files/courses/3/conversations/2"
    private val requests = AtomicInteger()
    private val executor = Executors.newCachedThreadPool()

    @Volatile
    private var status = 200

    @Volatile
    private var release = CountDownLatch(0)

    private lateinit var server: HttpServer
    private val serverUrl: String get() = "http://127.0.0.1:${server.address.port}"
    private val artemisContext by lazy {
        MutableStateFlow<ArtemisContext>(ArtemisContextImpl.LoggedIn(serverUrl, "token", "user"))
    }
    private val contextProvider = object : ArtemisContextProvider {
        override val stateFlow get() = artemisContext

        override fun setCourseId(courseId: Long) {}

        override fun clearCourseId() {}
    }

    @Before
    fun setUp() {
        clearFileProviderRoots()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = executor
        server.createContext("/api/core/files") { exchange ->
            requests.incrementAndGet()
            release.await(10, TimeUnit.SECONDS)
            runCatching {
                exchange.sendResponseHeaders(status, content.size.toLong())
                exchange.responseBody.use { it.write(content) }
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        release.countDown()
        server.stop(0)
        executor.shutdownNow()
        clearFileProviderRoots()
    }

    // FileProvider caches its roots in a static map, but Robolectric gives every test its own cache directory
    private fun clearFileProviderRoots() {
        val roots = ReflectionHelpers.getStaticField<HashMap<*, *>>(FileProvider::class.java, "sCache")
        synchronized(roots) { roots.clear() }
    }

    @Test
    fun `test GIVEN a post without files WHEN opening its menu THEN there is no files section`() {
        setupPost("Lorem ipsum", isConversationPrivate = false)

        openBottomSheet()

        composeTestRule.onNodeWithText(context.getString(R.string.post_files_title)).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN a public chat WHEN sharing an image THEN the file is shared without a dialog`() {
        setupPost("![photo.png]($uploads/1.png)", isConversationPrivate = false)

        shareFile("$serverUrl$uploads/1.png")

        composeTestRule.onNodeWithTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET).assertDoesNotExist()
        assertSharedFile("photo.png")
    }

    @Test
    fun `test GIVEN a private chat WHEN sharing a pdf THEN it is downloaded and shared only after the dialog`() {
        setupPost("[notes.pdf]($uploads/1.pdf)", isConversationPrivate = true)

        shareFile("$serverUrl$uploads/1.pdf")
        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        assertEquals(0, requests.get())
        assertNoActivityStarted()

        dialogButton(TEST_TAG_PRIVATE_SHARE_DIALOG).performClick()
        assertSharedFile("notes.pdf")
    }

    @Test
    fun `test GIVEN a file of an FAQ in a public chat WHEN sharing it THEN the copyright warning needs the permission`() {
        setupPost("[faq.pdf](/api/core/files/markdown/1.pdf)", isConversationPrivate = false)

        shareFile("$serverUrl/api/core/files/markdown/1.pdf")
        composeTestRule.onNodeWithTag(TEST_TAG_COPYRIGHT_SHARE_DIALOG).assertIsDisplayed()
        dialogButton(TEST_TAG_COPYRIGHT_SHARE_DIALOG).assertIsNotEnabled()

        composeTestRule.onNodeWithTag(TEST_TAG_COPYRIGHT_SHARE_CHECKBOX).performClick()
        dialogButton(TEST_TAG_COPYRIGHT_SHARE_DIALOG).performClick()
        assertSharedFile("faq.pdf")
    }

    @Test
    fun `test GIVEN the server refuses the file WHEN sharing it THEN an error is shown`() {
        status = 403
        setupPost("![photo.png]($uploads/1.png)", isConversationPrivate = false)

        shareFile("$serverUrl$uploads/1.png")

        val error = context.getString(R.string.post_file_share_error)
        composeTestRule.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            ShadowToast.getTextOfLatestToast() == error
        }
        assertNoActivityStarted()
    }

    @Test
    fun `test GIVEN a running download WHEN switching to another conversation THEN nothing is shared`() {
        assertChangeDropsDownload { conversationId = 3L }
    }

    @Test
    fun `test GIVEN a running download WHEN switching to another thread THEN nothing is shared`() {
        assertChangeDropsDownload { threadPostId = "other" }
    }

    @Test
    fun `test GIVEN a running download WHEN another account is signed in THEN nothing is shared`() {
        assertChangeDropsDownload { artemisContext.value = ArtemisContextImpl.LoggedIn(serverUrl, "token2", "other") }
    }

    @Test
    fun `test GIVEN a running download WHEN leaving the chat THEN nothing is shared`() {
        assertChangeDropsDownload { isShown = false }
    }

    @Test
    fun `test GIVEN an open dialog WHEN switching to another conversation THEN the dialog is dropped`() {
        setupMessageShare(isConversationPrivate = true)
        composeTestRule.runOnIdle { messageShare.shareText("Lorem", null) }
        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()

        conversationId = 3L

        composeTestRule.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        assertNoActivityStarted()
    }

    @Test
    fun `test GIVEN a running download WHEN sharing another file THEN only the first one is shared`() {
        release = CountDownLatch(1)
        setupMessageShare(isConversationPrivate = false)
        composeTestRule.runOnIdle { messageShare.shareFile(messageFile("1.png")) }
        composeTestRule.waitUntil(10_000) { requests.get() == 1 }

        composeTestRule.runOnIdle { messageShare.shareFile(messageFile("2.png")) }
        release.countDown()

        assertSharedFile("1.png")
        assertEquals(1, requests.get())
    }

    private var conversationId by mutableLongStateOf(2L)
    private var threadPostId by mutableStateOf<String?>("thread")
    private var isShown by mutableStateOf(true)
    private lateinit var messageShare: MessageShare

    private fun setupMessageShare(isConversationPrivate: Boolean) {
        composeTestRule.setContent {
            CompositionLocalProvider(LocalArtemisContextProvider provides contextProvider) {
                if (isShown) {
                    messageShare = rememberMessageShare(isConversationPrivate, 1L, conversationId, threadPostId)
                }
            }
        }
    }

    private fun messageFile(fileName: String) =
        MessageFile(ServerFile.of("$serverUrl$uploads/$fileName", serverUrl)!!, fileName, isImage = true)

    private fun assertChangeDropsDownload(change: () -> Unit) {
        release = CountDownLatch(1)
        setupMessageShare(isConversationPrivate = false)
        composeTestRule.runOnIdle { messageShare.shareFile(messageFile("1.png")) }
        composeTestRule.waitUntil(10_000) { requests.get() == 1 }

        composeTestRule.runOnIdle(change)
        composeTestRule.waitForIdle()
        release.countDown()
        executor.shutdown()
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))

        repeat(10) {
            Thread.sleep(20)
            assertNoActivityStarted()
        }
        assertEquals(context.getString(R.string.post_file_share_preparing), ShadowToast.getTextOfLatestToast())
    }

    private fun setupPost(content: String, isConversationPrivate: Boolean) {
        setupChatUi(
            posts = listOf(simplePost(otherUser).copy(content = content)),
            serverUrl = serverUrl,
            isConversationPrivate = isConversationPrivate,
            artemisContextProvider = contextProvider
        )
    }

    private fun openBottomSheet() {
        composeTestRule.onNodeWithTag(getTestTagForPost(simplePostId)).performSemanticsAction(SemanticsActions.OnLongClick)
        composeTestRule.onNodeWithTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET).assertIsDisplayed()
    }

    private fun shareFile(url: String) {
        openBottomSheet()
        composeTestRule.onNodeWithTag(testTagForMessageFileShare(url)).performScrollTo().performClick()
        composeTestRule.waitForIdle()
    }

    private fun dialogButton(dialogTag: String) =
        composeTestRule.onNode(hasText(context.getString(R.string.post_share)) and hasAnyAncestor(hasTestTag(dialogTag)))

    private fun assertNoActivityStarted() {
        shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
        assertNull(shadowOf(application).nextStartedActivity)
    }

    private fun assertSharedFile(name: String) {
        composeTestRule.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            shadowOf(application).peekNextStartedActivity() != null
        }
        val chooser = shadowOf(application).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        val uri = IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals(name, uri.lastPathSegment)
        assertArrayEquals(content, application.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        assertNoActivityStarted()
    }
}
