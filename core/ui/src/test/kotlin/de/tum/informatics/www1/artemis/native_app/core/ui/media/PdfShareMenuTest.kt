package de.tum.informatics.www1.artemis.native_app.core.ui.media

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.ArtemisPdfView
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfFile
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfShareFiles
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_COPYRIGHT_SHARE_CHECKBOX
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_COPYRIGHT_SHARE_DIALOG
import de.tum.informatics.www1.artemis.native_app.core.ui.share.TEST_TAG_PRIVATE_SHARE_DIALOG
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers

/** The Share action of the PDF reader copies the document off the main thread and never crashes on a failed share. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w600dp-h1200dp-mdpi", shadows = [FixturePdfRendererShadow::class, FixturePdfPageShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
class PdfShareMenuTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val application = shadowOf(ApplicationProvider.getApplicationContext<Application>())
    private val executors = mutableListOf<ExecutorService>()

    @Before
    fun setUp() {
        clearFileProviderRoots()
    }

    @After
    fun tearDown() {
        executors.forEach { it.shutdownNow() }
        File(context.cacheDir, PdfShareFiles.SHARE_DIRECTORY).deleteRecursively()
        clearFileProviderRoots()
    }

    /**
     * FileProvider caches its roots per authority in a static map, while Robolectric gives every test its own cache
     * directory, so a root cached by another test would make getUriForFile fail.
     */
    private fun clearFileProviderRoots() {
        val roots = ReflectionHelpers.getStaticField<HashMap<*, *>>(FileProvider::class.java, "sCache")
        synchronized(roots) { roots.clear() }
    }

    private fun sourcePdf(): File = folder.newFile("a".repeat(64) + ".pdf").apply { writeBytes(fixturePdf(2)) }

    private fun showReader(
        source: File,
        shareDispatcher: CoroutineDispatcher = Dispatchers.IO,
        readerContext: (Context) -> Context = { it },
        isShown: () -> Boolean = { true },
        shareNotice: ShareNotice = ShareNotice.NONE,
    ) {
        val pdf = PdfFile("", "", "Lecture 3.pdf", serverUrl = "", documentScopeKey = "share:${source.name}", localFile = source)
        compose.setContent {
            CompositionLocalProvider(LocalContext provides readerContext(LocalContext.current)) {
                MaterialTheme {
                    if (isShown()) ArtemisPdfView(Modifier.size(600.dp, 1200.dp), pdf, {}, shareNotice, shareDispatcher = shareDispatcher)
                }
            }
        }
        // The Share action needs the loaded document.
        compose.waitUntil(10_000) { compose.onAllNodes(hasText("of 2", substring = true)).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun openMenu() {
        compose.onNodeWithContentDescription(context.getString(R.string.pdf_view_actions)).performClick()
        compose.waitForIdle()
    }

    private fun shareButton() = compose.onNodeWithContentDescription(context.getString(R.string.pdf_view_share_menu_item))

    private fun tapShare() {
        shareButton().performClick()
        compose.waitForIdle()
    }

    private fun idleMainLooper() {
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun sharedFiles(): List<File> =
        File(context.cacheDir, PdfShareFiles.SHARE_DIRECTORY).walkTopDown().filter { it.isFile }.toList()

    private fun assertErrorShownAndNothingShared() {
        compose.waitUntil(10_000) { ShadowToast.getLatestToast() != null }
        idleMainLooper()
        assertEquals(context.getString(R.string.pdf_view_share_error), ShadowToast.getTextOfLatestToast())
        assertNull(application.peekNextStartedActivity())
        assertEquals(emptyList<File>(), sharedFiles())
        shareButton().assertIsEnabled()
    }

    /** Asserts that exactly one chooser was started and that it shares a content URI of a copy equal to [source]. */
    private fun assertOneChooserFor(source: File) {
        val chooser = application.nextStartedActivity
        assertNotNull(chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue(chooser.hasExtra(Intent.EXTRA_EXCLUDE_COMPONENTS))
        val send = chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        val uri = send.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!
        assertEquals("content", uri.scheme)
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        assertEquals("Lecture 3.pdf", uri.lastPathSegment)
        assertArrayEquals(source.readBytes(), context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        assertNull("Only one chooser may be started", application.peekNextStartedActivity())
    }

    private fun confirmShare() = compose.onNodeWithText(context.getString(R.string.share_dialog_confirm))

    @Test(timeout = 60_000)
    fun aPdfOfAPrivateConversationIsSharedOnlyAfterTheQuestion() {
        val source = sourcePdf()
        showReader(source, shareNotice = ShareNotice.PRIVATE_CONVERSATION)

        tapShare()
        compose.onNodeWithTag(TEST_TAG_PRIVATE_SHARE_DIALOG).assertIsDisplayed()
        compose.onNodeWithText(context.getString(R.string.share_dialog_cancel)).performClick()
        compose.waitForIdle()
        assertNull(application.peekNextStartedActivity())
        assertEquals(emptyList<File>(), sharedFiles())

        tapShare()
        confirmShare().performClick()
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            application.peekNextStartedActivity() != null
        }
        assertOneChooserFor(source)
    }

    @Test(timeout = 60_000)
    fun courseMaterialIsSharedOnlyWithThePermissionAndTheWarningComesEveryTime() {
        val source = sourcePdf()
        showReader(source, shareNotice = ShareNotice.COPYRIGHT)

        repeat(2) {
            tapShare()
            compose.onNodeWithTag(TEST_TAG_COPYRIGHT_SHARE_DIALOG).assertIsDisplayed()
            confirmShare().assertIsNotEnabled()
            confirmShare().performClick()
            compose.waitForIdle()
            assertNull(application.peekNextStartedActivity())

            compose.onNodeWithTag(TEST_TAG_COPYRIGHT_SHARE_CHECKBOX).performClick()
            confirmShare().assertIsEnabled()
            confirmShare().performClick()
            compose.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idle()
                application.peekNextStartedActivity() != null
            }
            assertOneChooserFor(source)
            compose.waitForIdle()
        }
    }

    @Test(timeout = 60_000)
    fun downloadAndShareAreVisibleAndTheMenuOnlySwitchesTheView() {
        showReader(sourcePdf())

        shareButton().assertIsDisplayed()
        compose.onNodeWithContentDescription(context.getString(R.string.pdf_view_download_menu_item)).assertIsDisplayed()

        openMenu()

        compose.onNode(hasText(context.getString(R.string.pdf_view_rotate_menu_item)).and(hasClickAction())).assertIsDisplayed()
        compose.onAllNodes(hasClickAction().and(hasAnyAncestor(isPopup()))).assertCountEquals(1)
    }

    @Test(timeout = 60_000)
    fun downloadAndShareAreDisabledWithoutALoadedDocument() {
        val pdf = PdfFile("", "", "Missing.pdf", serverUrl = "", documentScopeKey = "share:missing", localFile = File(folder.root, "missing.pdf"))
        compose.setContent {
            MaterialTheme { ArtemisPdfView(Modifier.size(600.dp, 1200.dp), pdf, {}, ShareNotice.NONE) }
        }
        compose.waitForIdle()

        shareButton().assertIsNotEnabled()
        compose.onNodeWithContentDescription(context.getString(R.string.pdf_view_download_menu_item)).assertIsNotEnabled()
    }

    @Test(timeout = 60_000)
    fun aFailedCopyShowsAnErrorInsteadOfCrashing() {
        val source = sourcePdf()
        showReader(source)
        // The reader keeps its own descriptor, so the document stays visible while the copy can no longer read it.
        source.delete()

        tapShare()

        assertErrorShownAndNothingShared()
    }

    @Test(timeout = 60_000)
    fun thePreparationRunsOnTheThreadOfTheShareDispatcher() {
        val source = sourcePdf()
        val executor = Executors.newSingleThreadExecutor { Thread(it, "pdf-share-test") }
        executors += executor
        val threads = java.util.Collections.synchronizedList(mutableListOf<Thread>())
        val recording =
            object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    executor.execute {
                        threads += Thread.currentThread()
                        block.run()
                    }
                }
            }
        showReader(source, shareDispatcher = recording)

        tapShare()
        compose.waitUntil(10_000) {
            shadowOf(Looper.getMainLooper()).idle()
            application.peekNextStartedActivity() != null
        }

        assertTrue(threads.isNotEmpty())
        assertTrue(threads.all { it.name.startsWith("pdf-share-test") })
        assertNotEquals(Looper.getMainLooper().thread, threads.first())
        assertOneChooserFor(source)
    }

    @Test(timeout = 60_000)
    fun aSecondTapWhilePreparingIsIgnored() {
        val source = sourcePdf()
        val shareDispatcher = StandardTestDispatcher()
        showReader(source, shareDispatcher = shareDispatcher)

        tapShare()
        idleMainLooper()
        // Nothing is copied on the main thread: the copy waits for the share dispatcher.
        assertEquals(emptyList<File>(), sharedFiles())
        assertNull(application.peekNextStartedActivity())

        shareButton().assertIsNotEnabled()
        shareButton().performClick()
        compose.waitForIdle()

        shareDispatcher.scheduler.advanceUntilIdle()
        idleMainLooper()

        assertEquals(1, sharedFiles().size)
        assertOneChooserFor(source)
        shareButton().assertIsEnabled()
    }

    @Test(timeout = 60_000)
    fun leavingTheReaderWhilePreparingOpensNoChooser() {
        val source = sourcePdf()
        val shareDispatcher = StandardTestDispatcher()
        var isShown by mutableStateOf(true)
        showReader(source, shareDispatcher = shareDispatcher, isShown = { isShown })

        tapShare()
        isShown = false
        compose.waitForIdle()
        shareDispatcher.scheduler.advanceUntilIdle()
        idleMainLooper()

        assertNull(application.peekNextStartedActivity())
        assertNull(ShadowToast.getLatestToast())
    }

    @Test(timeout = 60_000)
    fun aCopyThatFailsAfterLeavingTheReaderShowsNoError() {
        val source = sourcePdf()
        val executor = Executors.newSingleThreadExecutor { Thread(it, "pdf-share-test") }
        executors += executor
        val dispatcher = executor.asCoroutineDispatcher()
        val started = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        var isShown by mutableStateOf(true)
        showReader(
            source,
            shareDispatcher = dispatcher,
            readerContext = { base ->
                object : ContextWrapper(base) {
                    override fun getCacheDir(): File {
                        // Hold the preparation on the share thread until the reader is gone.
                        // Coroutine debugging appends the coroutine name to the thread name.
                        if (Thread.currentThread().name.startsWith("pdf-share-test")) {
                            started.countDown()
                            proceed.await()
                        }
                        return super.getCacheDir()
                    }
                }
            },
            isShown = { isShown },
        )

        tapShare()
        // The share coroutine starts on the main looper, which is this thread, so pump it while waiting.
        compose.waitUntil(10_000) { started.count == 0L }
        isShown = false
        compose.waitForIdle()
        // The copy now fails while it is still running.
        source.delete()
        proceed.countDown()
        executor.shutdown()
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS))
        idleMainLooper()

        assertNull(application.peekNextStartedActivity())
        assertNull(ShadowToast.getLatestToast())
    }

    @Test(timeout = 60_000)
    fun aShareDirectoryThatCannotBeCreatedShowsTheError() {
        val source = sourcePdf()
        // A file in place of the share directory makes creating the directory for the copy fail.
        val blocker = File(context.cacheDir, PdfShareFiles.SHARE_DIRECTORY).apply { writeText("not a directory") }
        showReader(source)

        tapShare()

        compose.waitUntil(10_000) { ShadowToast.getLatestToast() != null }
        idleMainLooper()
        assertEquals(context.getString(R.string.pdf_view_share_error), ShadowToast.getTextOfLatestToast())
        assertNull(application.peekNextStartedActivity())
        assertTrue(blocker.isFile)
    }

    @Test(timeout = 60_000)
    fun aChooserThatCannotBeStartedShowsTheError() {
        val source = sourcePdf()
        showReader(
            source,
            readerContext = { base ->
                object : ContextWrapper(base) {
                    override fun startActivity(intent: Intent?) {
                        throw ActivityNotFoundException("No chooser")
                    }
                }
            },
        )

        tapShare()

        compose.waitUntil(10_000) { ShadowToast.getLatestToast() != null }
        idleMainLooper()
        assertEquals(context.getString(R.string.pdf_view_share_error), ShadowToast.getTextOfLatestToast())
        shareButton().assertIsEnabled()
    }
}
