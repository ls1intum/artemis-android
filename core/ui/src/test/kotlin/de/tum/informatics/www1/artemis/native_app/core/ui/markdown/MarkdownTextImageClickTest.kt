package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import android.os.Looper
import android.os.SystemClock
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.TEST_TAG_IMAGE_VIEWER_CLOSE
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.TEST_TAG_IMAGE_VIEWER_SHARE
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.LocalMarkdownLinkResolver
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.MarkdownLinkResolverImpl
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.core.ui.share.LocalShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_COPYRIGHT_SHARE_DIALOG
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_PRIVATE_SHARE_DIALOG
import io.noties.markwon.image.AsyncDrawableSpan
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * Taps are dispatched as real touch events to the text view, so the span hit testing of the link movement method
 * and the click of the text view itself (which opens the thread in the conversation) are both exercised. Native
 * graphics give the text a real layout, so the tapped positions match the characters.
 */
@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MarkdownTextImageClickTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val textViewId = View.generateViewId()
    private val imageUrl = "https://artemis.test/api/core/files/attachments/diagram.png"
    private val linkUrl = "https://www.tum.de/"

    private val imageProvider = RecordingImageProvider()
    private val openedLinks = mutableListOf<String>()
    private var messageClicks = 0
    private var messageLongClicks = 0
    private var previewsEnabled by mutableStateOf(true)
    private var surroundings by mutableStateOf(ShareNotice.NONE)

    private val contextProvider = object : ArtemisContextProvider {
        override val stateFlow = MutableStateFlow<ArtemisContext>(
            ArtemisContextImpl.LoggedIn("https://artemis.test", "token", "alice")
        )

        override fun setCourseId(courseId: Long) = Unit
        override fun clearCourseId() = Unit
    }

    private val linkOpener = object : LinkOpener {
        override fun openLink(url: String) {
            openedLinks += url
        }
    }

    @Before
    fun setUp() {
        ArtemisImageProviderStub.setup(compose.activity)
    }

    private fun setMessage(markdown: String) {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(
                    LocalArtemisContextProvider provides contextProvider,
                    LocalLinkOpener provides linkOpener,
                    LocalMarkdownLinkResolver provides MarkdownLinkResolverImpl(),
                    LocalArtemisImageProvider provides imageProvider,
                    LocalShareNotice provides surroundings,
                ) {
                    ProvideMarkwon {
                        CompositionLocalProvider(LocalMarkdownImagePreviewsEnabled provides previewsEnabled) {
                            MarkdownText(
                                markdown = markdown,
                                modifier = Modifier.fillMaxWidth(),
                                viewId = textViewId,
                                onClick = { messageClicks++ },
                                onLongClick = { messageLongClicks++ }
                            )
                        }
                    }
                }
            }
        }
        idle()
    }

    private fun idle() {
        compose.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun textView(): TextView = compose.activity.findViewById(textViewId)

    /**
     * Taps the middle of the characters from [start] (inclusive) to [end] (exclusive), or holds the finger there for a
     * long press before lifting it.
     */
    private fun tapCharacters(start: Int, end: Int, isLongPress: Boolean = false) {
        val textView = textView()
        val layout = textView.layout
        val line = layout.getLineForOffset(start)
        val left = layout.getPrimaryHorizontal(start)
        val right = if (layout.getLineForOffset(end) == line && end < textView.text.length) {
            layout.getPrimaryHorizontal(end)
        } else {
            layout.getLineRight(line)
        }
        val x = textView.totalPaddingLeft + (left + right) / 2f
        val y = textView.totalPaddingTop + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        compose.runOnUiThread { textView.dispatchTouchEvent(down) }
        if (isLongPress) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() + 200L))
        }
        val upTime = if (isLongPress) SystemClock.uptimeMillis() else downTime + 50
        val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, x, y, 0)
        compose.runOnUiThread { textView.dispatchTouchEvent(up) }
        down.recycle()
        up.recycle()
        idle()
    }

    private fun tapImage(isLongPress: Boolean = false) {
        val text = textView().text as Spanned
        val imageSpan = text.getSpans(0, text.length, AsyncDrawableSpan::class.java).single()
        tapCharacters(text.getSpanStart(imageSpan), text.getSpanEnd(imageSpan), isLongPress)
    }

    private fun tapText(fragment: String, isLongPress: Boolean = false) {
        val start = textView().text.indexOf(fragment)
        assertTrue("'$fragment' not found", start >= 0)
        tapCharacters(start, start + fragment.length, isLongPress)
    }

    private fun assertViewerShown(shown: Boolean) {
        val nodes = compose.onAllNodesWithTag(TEST_TAG_IMAGE_VIEWER_CLOSE).fetchSemanticsNodes()
        assertEquals(if (shown) 1 else 0, nodes.size)
    }

    @Test
    fun `tapping an image opens the viewer with the image url and not the thread`() {
        setMessage("Here is the diagram ![diagram.png]($imageUrl) for you")

        tapImage()

        assertViewerShown(true)
        assertEquals(imageUrl, imageProvider.viewerRequestedUrls.last())
        assertEquals(0, messageClicks)
        assertEquals(emptyList<String>(), openedLinks)
    }

    @Test
    fun `sharing an image of a private conversation from the viewer asks first`() {
        surroundings = ShareNotice.PRIVATE_CONVERSATION
        setMessage("Here is the diagram ![diagram.png](https://artemis.test/api/core/files/courses/1/conversations/2/diagram.png)")

        tapImage()
        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_SHARE).performClick()
        idle()

        compose.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        assertNull(shadowOf(compose.activity).peekNextStartedActivity())
    }

    @Test
    fun `sharing an image of a lecture from the viewer shows the copyright warning, also in a public channel`() {
        setMessage("Here is the diagram ![diagram.png]($imageUrl) for you")

        tapImage()
        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_SHARE).performClick()
        idle()

        compose.onNodeWithTag(TEST_TAG_COPYRIGHT_SHARE_DIALOG).assertIsDisplayed()
        assertNull(shadowOf(compose.activity).peekNextStartedActivity())
    }

    @Test
    fun `long pressing an image does not open the viewer, a tap afterwards does`() {
        setMessage("Here is the diagram ![diagram.png]($imageUrl) for you")

        tapImage(isLongPress = true)

        assertEquals(1, messageLongClicks)
        assertViewerShown(false)
        assertEquals(0, messageClicks)

        tapImage()

        assertViewerShown(true)
        assertEquals(1, messageLongClicks)
    }

    @Test
    fun `long pressing a link does not open the link`() {
        setMessage("Read [the docs]($linkUrl) first")

        tapText("the docs", isLongPress = true)

        assertEquals(1, messageLongClicks)
        assertEquals(emptyList<String>(), openedLinks)
        assertEquals(0, messageClicks)
    }

    @Test
    fun `tapping a link opens the link and neither the viewer nor the thread`() {
        setMessage("Read [the docs]($linkUrl) and ![diagram.png]($imageUrl)")

        tapText("the docs")

        assertEquals(listOf(linkUrl), openedLinks)
        assertViewerShown(false)
        assertEquals(0, messageClicks)
    }

    @Test
    fun `tapping plain text opens the thread and not the viewer`() {
        setMessage("Some plain words before ![diagram.png]($imageUrl)")

        tapText("plain words")

        assertEquals(1, messageClicks)
        assertViewerShown(false)
    }

    @Test
    fun `tapping a linked image opens its link`() {
        setMessage("Logo [![diagram.png]($imageUrl)]($linkUrl) end")

        tapImage()

        assertEquals(listOf(linkUrl), openedLinks)
        assertViewerShown(false)
    }

    @Test
    fun `without image previews tapping an image opens the thread as before`() {
        previewsEnabled = false
        setMessage("Here is the diagram ![diagram.png]($imageUrl) for you")

        tapImage()

        assertEquals(1, messageClicks)
        assertViewerShown(false)
    }

    @Test
    fun `turning image previews off makes an image tap open the thread again`() {
        setMessage("Here is the diagram ![diagram.png]($imageUrl) for you")
        previewsEnabled = false
        idle()

        tapImage()

        assertEquals(1, messageClicks)
        assertViewerShown(false)
    }

    @Test
    fun `closing the viewer hides it and the next image tap opens it again`() {
        setMessage("Here is the diagram ![diagram.png]($imageUrl) for you")
        tapImage()

        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_CLOSE).performClick()
        idle()
        assertViewerShown(false)

        tapImage()
        assertViewerShown(true)
        assertEquals(0, messageClicks)
    }
}
