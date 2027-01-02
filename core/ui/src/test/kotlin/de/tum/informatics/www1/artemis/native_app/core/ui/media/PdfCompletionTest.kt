package de.tum.informatics.www1.artemis.native_app.core.ui.media

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.*
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.state.VerticalPdfReaderState
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [FixturePdfRendererShadow::class, FixturePdfPageShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
class PdfCompletionTest {
    private val requests = CopyOnWriteArrayList<String>()

    @Test(timeout = 60000)
    fun completionIsRequestedOnceAfterThePdfWasLoaded() {
        val results = load(pdfStatus = 200, completionStatus = 200)

        assertEquals(List(2) { LoadResult(pageCount = 3, error = null) }, results)
        assertEquals(
            listOf("GET /merge-pdf jwt=test-token", "PUT /merge-pdf/completion jwt=test-token"),
            requests,
        )
    }

    @Test(timeout = 60000)
    fun olderServerWithoutCompletionDoesNotDisturbTheReader() {
        val results = load(pdfStatus = 200, completionStatus = 404)

        assertEquals(List(2) { LoadResult(pageCount = 3, error = null) }, results)
        assertEquals(2, requests.size)
    }

    @Test(timeout = 60000)
    fun pdfThatCouldNotBeLoadedIsNotCompleted() {
        val results = load(pdfStatus = 404, completionStatus = 200)

        assertTrue(results.all { it.error != null })
        assertTrue(requests.none { it.startsWith("PUT") })
    }

    private data class LoadResult(val pageCount: Int, val error: Throwable?)

    /** Loads the same file twice, as after a rotation. */
    private fun load(pdfStatus: Int, completionStatus: Int): List<LoadResult> = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { e ->
            requests += "${e.requestMethod} ${e.requestURI} ${e.requestHeaders.getFirst("Cookie")}"
            if (e.requestMethod == "PUT") {
                e.sendResponseHeaders(completionStatus, -1)
            } else {
                val bytes = fixturePdf(3)
                e.sendResponseHeaders(pdfStatus, bytes.size.toLong())
                e.responseBody.use { it.write(bytes) }
            }
            e.close()
        }
        server.start()
        val origin = "http://127.0.0.1:${server.address.port}"
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val file =
            PdfFile(
                "$origin/merge-pdf",
                "test-token",
                "Lecture.pdf",
                origin,
                "completion",
                completionUrl = "$origin/merge-pdf/completion",
            )
        val pageOwner = file.retainOpenDocument()
        try {
            List(2) {
                val state = VerticalPdfReaderState(file)
                file.load(scope, context, state, 200, 900, true).join()
                LoadResult(state.pdfPageCount, state.error).also { state.close() }
            }
        } finally {
            pageOwner.close()
            scope.cancel()
            server.stop(0)
        }
    }
}
