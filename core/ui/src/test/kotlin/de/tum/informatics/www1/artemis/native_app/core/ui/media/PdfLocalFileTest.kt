package de.tum.informatics.www1.artemis.native_app.core.ui.media

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfFile
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.VerticalPdfView
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.state.VerticalPdfReaderState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The exercise review renders an already authenticated file it owns (`PdfFile(localFile = ...)`).
 * That file must be shown as is: no network access, no copy in the shared document cache, and the
 * reader must never delete the caller's file when it is closed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w600dp-h1200dp-mdpi", shadows = [FixturePdfRendererShadow::class, FixturePdfPageShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
class PdfLocalFileTest {
    @get:Rule val compose = createComposeRule()
    @get:Rule val folder = TemporaryFolder()

    @Test(timeout = 60000)
    fun localFileIsRenderedWithoutNetworkOrCacheCopy() {
        val local = folder.newFile("review.pdf").apply { writeBytes(fixturePdf(4)) }
        val cacheDir = ApplicationProvider.getApplicationContext<Context>().cacheDir
        val cacheBefore = cacheDir.walkTopDown().filter { it.isFile }.map { it.name }.toSet()

        // No server and no token: loading can only succeed by reading the local file.
        val state = VerticalPdfReaderState(
            PdfFile("", "", "review.pdf", serverUrl = "", documentScopeKey = "review:review.pdf", localFile = local),
            isZoomEnabled = true,
        )
        compose.setContent {
            Box(Modifier.size(200.dp, 1000.dp)) { VerticalPdfView(state, Modifier.size(200.dp, 1000.dp)) }
        }
        compose.waitUntil(10000) { state.pdfPageCount == 4 }
        compose.runOnIdle {
            assertNull("A local file must not produce a load error", state.error)
            assertEquals("The reader shows the caller's file itself", local.absolutePath, state.file?.absolutePath)
            assertEquals("The first page is the first visible page", 1, state.firstVisiblePage)
            val cacheAfter = cacheDir.walkTopDown().filter { it.isFile }.map { it.name }.toSet()
            assertEquals("The local file must not be copied into the document cache", cacheBefore, cacheAfter)
        }

        state.close()
        assertTrue("Closing the reader must not delete the caller's file", local.exists())
        assertNull(state.file)
    }

    @Test(timeout = 60000)
    fun firstVisiblePageFollowsScrolling() {
        val local = folder.newFile("deck.pdf").apply { writeBytes(fixturePdf(3)) }
        val state = VerticalPdfReaderState(
            PdfFile("", "", "deck.pdf", serverUrl = "", documentScopeKey = "review:deck.pdf", localFile = local),
        )
        compose.setContent {
            Box(Modifier.size(200.dp, 1000.dp)) { VerticalPdfView(state, Modifier.size(200.dp, 1000.dp)) }
            LaunchedEffect(state.pdfPageCount) { if (state.pdfPageCount > 0) state.lazyState.scrollToItem(2) }
        }
        compose.waitUntil(10000) { state.pdfPageCount == 3 }
        compose.runOnIdle {
            assertEquals(3, state.firstVisiblePage)
            assertEquals(state.currentPage, state.firstVisiblePage)
        }
    }
}
