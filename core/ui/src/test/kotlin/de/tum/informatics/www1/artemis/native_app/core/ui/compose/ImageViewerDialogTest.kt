package de.tum.informatics.www1.artemis.native_app.core.ui.compose

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_PRIVATE_SHARE_DIALOG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.io.File
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class ImageViewerDialogTest {

    @get:Rule
    val compose = createComposeRule()

    private val container = Size(1000f, 2000f)

    @Before
    fun setUp() {
        clearFileProviderRoots()
        ArtemisImageProviderStub.setup(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() {
        clearFileProviderRoots()
    }

    // FileProvider caches its roots in a static map, but Robolectric gives every test its own cache directory
    private fun clearFileProviderRoots() {
        val roots = ReflectionHelpers.getStaticField<HashMap<*, *>>(FileProvider::class.java, "sCache")
        synchronized(roots) { roots.clear() }
    }

    private fun zoomScale(): Float =
        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_IMAGE).fetchSemanticsNode().config[ImageZoomScaleKey]

    @Test
    fun `close button dismisses the viewer and reopening starts unzoomed`() {
        var isOpen by mutableStateOf(true)
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalArtemisImageProvider provides ArtemisImageProviderStub()) {
                    Text("Message")
                    if (isOpen) {
                        ImageViewerDialog(
                            url = "https://artemis.test/api/core/files/diagram.png",
                            description = "diagram.png",
                            shareNotice = ShareNotice.NONE,
                            onDismissRequest = { isOpen = false }
                        )
                    }
                }
            }
        }

        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_IMAGE).assertContentDescriptionEquals("diagram.png")
        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_SHARE).assertIsEnabled()
        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_IMAGE).performTouchInput { doubleClick(center) }
        compose.waitForIdle()
        assertEquals(2.5f, zoomScale())

        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_CLOSE).performClick()
        compose.waitForIdle()
        assertEquals(false, isOpen)
        assertEquals(0, compose.onAllNodesWithTag(TEST_TAG_IMAGE_VIEWER_IMAGE).fetchSemanticsNodes().size)

        isOpen = true
        compose.waitForIdle()
        assertEquals(1f, zoomScale())
    }

    @Test
    fun `double tap zooms in at the tapped point and a second double tap zooms out`() {
        val state = ImageZoomState()

        state.onDoubleTap(Offset(250f, 500f), container, container)

        assertEquals(2.5f, state.scale)
        // The tapped point, 250 left and 500 above the centre, stays under the finger.
        assertEquals(Offset(375f, 750f), state.offset)

        state.onDoubleTap(Offset(500f, 1000f), container, container)

        assertEquals(1f, state.scale)
        assertEquals(Offset.Zero, state.offset)
    }

    @Test
    fun `pinch zoom stays between one and five times`() {
        val state = ImageZoomState()

        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset.Zero, zoom = 0.5f, containerSize = container, imageSize = container)
        assertEquals(1f, state.scale)

        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset.Zero, zoom = 20f, containerSize = container, imageSize = container)
        assertEquals(5f, state.scale)
    }

    @Test
    fun `panning is only possible while zoomed and stays within the image`() {
        val state = ImageZoomState()

        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset(300f, 300f), zoom = 1f, containerSize = container, imageSize = container)
        assertEquals(Offset.Zero, state.offset)

        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset.Zero, zoom = 2f, containerSize = container, imageSize = container)
        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset(10_000f, -10_000f), zoom = 1f, containerSize = container, imageSize = container)

        // At 2x the image is 1000 wider and 2000 higher than the screen: it can move by half of that.
        assertEquals(Offset(500f, -1000f), state.offset)
    }

    @Test
    fun `a wide image can only be moved as far as its zoomed size exceeds the screen`() {
        val state = ImageZoomState()
        // Fitted into 1000 x 2000, a 1000 x 500 image is 1000 x 500 on screen; at 5x it is 5000 x 2500.
        val wideImage = Size(1000f, 500f)

        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset.Zero, zoom = 5f, containerSize = container, imageSize = wideImage)
        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset(-10_000f, 10_000f), zoom = 1f, containerSize = container, imageSize = wideImage)

        assertEquals(Offset(-2000f, 250f), state.offset)

        state.onTransform(centroid = Offset(500f, 1000f), pan = Offset.Zero, zoom = 0.5f, containerSize = container, imageSize = wideImage)

        // At 2.5x the image is 1250 high, less than the screen, so it cannot move vertically.
        assertEquals(0f, state.offset.y)
    }

    @Test
    fun `after a rotation the zoomed image is moved back within the new bounds`() {
        val state = ImageZoomState()
        val landscape = Size(2000f, 1000f)
        val portrait = Size(1000f, 2000f)
        val wideImage = Size(2000f, 1000f)

        state.onTransform(centroid = Offset(1000f, 500f), pan = Offset.Zero, zoom = 5f, containerSize = landscape, imageSize = wideImage)
        state.onTransform(centroid = Offset(1000f, 500f), pan = Offset(10_000f, 0f), zoom = 1f, containerSize = landscape, imageSize = wideImage)
        assertEquals(Offset(4000f, 0f), state.offset)

        state.onSizeChanged(containerSize = portrait, imageSize = wideImage)

        // Fitted into 1000 x 2000 the image is 1000 x 500, at 5x 5000 x 2500.
        assertEquals(5f, state.scale)
        assertEquals(Offset(2000f, 0f), state.offset)
    }

    @Test
    fun `share writes the loaded image to its own cache file and opens the share sheet`() {
        showImage(ShareNotice.NONE)

        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_SHARE).performClick()

        assertImageIsShared()
    }

    @Test
    fun `an image of a private conversation is shared once the user confirmed it`() {
        showImage(ShareNotice.PRIVATE_CONVERSATION)

        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_SHARE).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).peekNextStartedActivity())

        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.share_dialog_confirm)).performClick()

        assertImageIsShared()
    }

    @Test
    fun `an image of a private conversation is not shared if the user cancels`() {
        showImage(ShareNotice.PRIVATE_CONVERSATION)

        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_SHARE).performClick()
        compose.onNodeWithText(RuntimeEnvironment.getApplication().getString(R.string.share_dialog_cancel)).performClick()
        compose.waitForIdle()

        compose.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertDoesNotExist()
        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEWER_SHARE).assertIsEnabled()
        assertNull(shadowOf(RuntimeEnvironment.getApplication()).peekNextStartedActivity())
    }

    private fun showImage(shareNotice: ShareNotice) {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalArtemisImageProvider provides ArtemisImageProviderStub()) {
                    ImageViewerDialog(
                        url = "https://artemis.test/api/core/files/diagram.jpg",
                        description = null,
                        shareNotice = shareNotice,
                        onDismissRequest = {}
                    )
                }
            }
        }
    }

    private fun assertImageIsShared() {
        compose.waitUntil(timeoutMillis = 5_000) {
            shadowOf(RuntimeEnvironment.getApplication()).peekNextStartedActivity() != null
        }

        val chooser = shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val share = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        val uri = share.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("diagram.png", uri.lastPathSegment)
        val cachedFiles = File(RuntimeEnvironment.getApplication().cacheDir, "shared_images").walkTopDown()
            .filter { it.isFile }
            .toList()
        assertEquals(listOf("diagram.png"), cachedFiles.map { it.name })
        assertTrue(cachedFiles.single().length() > 0)
    }

    @Test
    fun `share file name uses the image name with a png extension`() {
        assertEquals("diagram.png", imageShareFileName("https://artemis.test/api/core/files/diagram.jpg"))
        assertEquals("my_photo.png", imageShareFileName("https://artemis.test/files/my photo.webp"))
        assertEquals("image.png", imageShareFileName("https://artemis.test/"))
    }
}
