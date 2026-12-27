package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.os.SystemClock
import android.text.Spanned
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.SuccessResult
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.TEST_TAG_IMAGE_VIEWER_CLOSE
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import io.noties.markwon.image.AsyncDrawableSpan
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

/**
 * As on iOS, tapping an image in the thread opens the image viewer, while tapping it in the conversation opens the
 * thread. Taps are real touch events on the message text view (native graphics give it a real layout).
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConversationImageViewerUiTest : BaseChatUITest() {

    private val imageUrl = "https://artemis.test/api/core/files/attachments/diagram.png"
    private val imageMessage = "Look at ![diagram.png]($imageUrl) please"

    /** Loads Markdown images (Coil 2, used by Markwon) as a bitmap of known size without network access. */
    private val imageProvider = object : ArtemisImageProvider {
        override suspend fun loadArtemisImage(context: Context, imagePath: String): ImageResult =
            ErrorResult(null, ImageRequest.Builder(context).data(imagePath).build(), IllegalStateException())

        @Composable
        override fun rememberArtemisImageRequest(imagePath: String): ImageRequest =
            rememberArtemisImageRequestByUrl(imagePath)

        @Composable
        override fun rememberArtemisImageRequestByUrl(imageUrl: String): ImageRequest {
            val context = LocalContext.current
            return remember(imageUrl) { ImageRequest.Builder(context).data(imageUrl).build() }
        }

        @Composable
        override fun rememberArtemisImageLoader(): coil.ImageLoader {
            val context = LocalContext.current
            return remember {
                coil.ImageLoader.Builder(context)
                    .components {
                        add(Interceptor { chain ->
                            SuccessResult(
                                drawable = BitmapDrawable(
                                    context.resources,
                                    Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
                                ),
                                request = chain.request,
                                dataSource = DataSource.MEMORY
                            )
                        })
                    }
                    .build()
            }
        }
    }

    @Before
    fun setUp() {
        ArtemisImageProviderStub.setup(InstrumentationRegistry.getInstrumentation().targetContext)
    }

    private fun idle() {
        composeTestRule.waitForIdle()
        shadowOf(Looper.getMainLooper()).idle()
        composeTestRule.waitForIdle()
    }

    private fun resumedActivity(): Activity {
        var activity: Activity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(Stage.RESUMED)
                .single()
        }
        return activity!!
    }

    private fun findTextView(view: View, content: String): TextView? = when {
        view is TextView && view.text.toString().startsWith(content) -> view
        view is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { findTextView(view.getChildAt(it), content) }
        else -> null
    }

    private fun tapImageOfMessage() {
        idle()
        val textView = requireNotNull(findTextView(resumedActivity().window.decorView, "Look at")) {
            "Message text view not found"
        }
        val text = textView.text as Spanned
        val imageSpan = text.getSpans(0, text.length, AsyncDrawableSpan::class.java).single()
        val start = text.getSpanStart(imageSpan)
        val layout = textView.layout
        val line = layout.getLineForOffset(start)
        val x = textView.totalPaddingLeft + (layout.getLineLeft(line) + layout.getLineRight(line)) / 2f
        val y = textView.totalPaddingTop + (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f

        val downTime = SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val up = MotionEvent.obtain(downTime, downTime + 50, MotionEvent.ACTION_UP, x, y, 0)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            textView.dispatchTouchEvent(down)
            textView.dispatchTouchEvent(up)
        }
        down.recycle()
        up.recycle()
        idle()
    }

    private fun viewerCount(): Int =
        composeTestRule.onAllNodesWithTag(TEST_TAG_IMAGE_VIEWER_CLOSE).fetchSemanticsNodes().size

    @Test
    fun `tapping an image in the thread opens the image viewer`() {
        setupThreadUi(post = posts[2].copy(content = imageMessage), imageProvider = imageProvider)

        tapImageOfMessage()

        assertEquals(1, viewerCount())
    }

    @Test
    fun `tapping an image in the conversation opens the thread and not the image viewer`() {
        val openedThreads = mutableListOf<StandalonePostId>()
        setupChatUi(
            posts = listOf(posts[2].copy(content = imageMessage)),
            imageProvider = imageProvider,
            onClickViewPost = { openedThreads += it }
        )

        tapImageOfMessage()

        assertEquals(1, openedThreads.size)
        assertEquals(0, viewerCount())
    }
}
