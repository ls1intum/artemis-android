package de.tum.informatics.www1.artemis.native_app.core.ui.compose

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl.ArtemisImageProviderStub
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.ImageFile
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.ImageShareFiles
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_COPYRIGHT_SHARE_CHECKBOX
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_COPYRIGHT_SHARE_DIALOG
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
class ArtemisImageViewShareTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val application = shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())

    @Before
    fun setUp() {
        clearFileProviderRoots()
        ArtemisImageProviderStub.setup(context)
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun tearDown() {
        SingletonImageLoader.reset()
        File(context.cacheDir, ImageShareFiles.SHARE_DIRECTORY).deleteRecursively()
        clearFileProviderRoots()
    }

    /**
     * FileProvider caches its roots per authority in a static map. Robolectric gives every test its own cache
     * directory but reuses the class loader for tests with the same configuration, so a cached root of another test
     * would make getUriForFile fail here, and ours would make it fail in a later test.
     */
    private fun clearFileProviderRoots() {
        val roots = ReflectionHelpers.getStaticField<HashMap<*, *>>(FileProvider::class.java, "sCache")
        synchronized(roots) {
            roots.clear()
        }
    }

    @Test
    fun `share writes the loaded image to its own cache file and opens the chooser with its content uri`() {
        showImage(ShareNotice.NONE)

        val first = shareAndReadSharedFile()
        val second = shareAndReadSharedFile()

        assertNotEquals(first, second)
        assertTrue(first.exists())
    }

    @Test
    fun `an image of a lecture is shared only with the permission`() {
        showImage(ShareNotice.COPYRIGHT)

        tapShare()

        val confirm = compose.onNodeWithText(context.getString(R.string.share_dialog_confirm))
        compose.onNodeWithTag(TEST_TAG_COPYRIGHT_SHARE_DIALOG).assertIsDisplayed()
        confirm.assertIsNotEnabled()
        confirm.performClick()
        compose.waitForIdle()
        assertNull(application.peekNextStartedActivity())

        compose.onNodeWithTag(TEST_TAG_COPYRIGHT_SHARE_CHECKBOX).performClick()
        confirm.performClick()
        readSharedFile()
    }

    private fun showImage(shareNotice: ShareNotice) {
        compose.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalArtemisImageProvider provides ArtemisImageProviderStub()) {
                    ArtemisImageView(
                        imageFile = ImageFile(
                            url = "https://artemis.test/api/core/files/attachments/diagram.jpg",
                            authToken = "",
                            filename = "diagram.jpg",
                            serverUrl = "https://artemis.test"
                        ),
                        shareNotice = shareNotice,
                        dismiss = {}
                    )
                }
            }
        }
    }

    private fun shareAndReadSharedFile(): File {
        tapShare()
        return readSharedFile()
    }

    private fun tapShare() {
        val shareText = context.getString(R.string.image_view_share_menu_item)
        compose.onNodeWithTag(TEST_TAG_IMAGE_VIEW_MENU).performClick()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(isEnabled().and(hasText(shareText)))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText(shareText).performClick()
    }

    private fun readSharedFile(): File {
        compose.waitUntil(timeoutMillis = 5_000) { application.peekNextStartedActivity() != null }
        val chooser = application.nextStartedActivity

        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue(chooser.hasExtra(Intent.EXTRA_EXCLUDE_COMPONENTS))
        val share = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        assertNotNull(share)
        assertEquals(Intent.ACTION_SEND, share!!.action)
        assertTrue(share.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = share.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        assertNotNull(uri)
        assertEquals("content", uri!!.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)

        // The file provider maps its "cache" root to the cache directory (res/xml/file_paths.xml).
        val path = uri.path.orEmpty()
        val file = File(context.cacheDir, path.removePrefix("/cache/"))
        assertTrue("shared file ${file.path} must exist", file.isFile)
        assertTrue(file.length() > 0)
        val decoded = BitmapFactory.decodeFile(file.path)
        assertNotNull(decoded)
        // The stub's fake image is 100 x 100 pixels.
        assertEquals(100, decoded.width)
        assertEquals(100, decoded.height)
        assertTrue(path, path.startsWith("/cache/shared_images/"))
        assertEquals("diagram.png", uri.lastPathSegment)
        return file
    }
}
