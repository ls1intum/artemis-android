package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageKind
import de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest
import de.tum.informatics.www1.artemis.native_app.core.ui.media.mediaPageScope
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(
    application = NavigationBoundaryTestApplication::class,
    sdk = [34],
    shadows = [OnePagePdfRendererShadow::class, OnePagePdfPageShadow::class],
)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
class LectureMediaCompletionTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val requests = CopyOnWriteArrayList<String>()

    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { exchange ->
                requests += "${exchange.requestMethod} ${exchange.requestURI} ${exchange.requestHeaders.getFirst("Cookie")}"
                val body = if (exchange.requestMethod == "GET") "PDF".toByteArray() else ByteArray(0)
                exchange.sendResponseHeaders(200, if (body.isEmpty()) -1 else body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            start()
        }

    @After
    fun stopServices() {
        server.stop(0)
        stopKoin()
    }

    @Test
    fun theCompletionUrlOfTheRequestGetsAPutRequestAfterThePdfWasLoaded() {
        val origin = "http://127.0.0.1:${server.address.port}"
        val session = ArtemisContextImpl.LoggedIn(origin, "session-token", "alice")
        val provider =
            object : ArtemisContextProvider {
                override val stateFlow = MutableStateFlow<ArtemisContext>(session)

                override fun setCourseId(courseId: Long) {}

                override fun clearCourseId() {}
            }
        loadKoinModules(module { single<ArtemisContextProvider> { provider } })
        val request =
            MediaPageRequest(
                "$origin/merge-pdf",
                "Lecture",
                "lecture/1/merge-pdf",
                mediaPageScope(session),
                MediaPageKind.PDF,
                ShareNotice.COPYRIGHT,
                completionUrl = "$origin/merge-pdf/completion",
            )
        val intent = LectureMediaActivity.intent(ApplicationProvider.getApplicationContext<Context>(), request)

        val activity = Robolectric.buildActivity(LectureMediaActivity::class.java, intent).setup()
        compose.waitUntil(timeoutMillis = 60_000) { requests.size >= 2 }

        assertEquals(
            listOf("GET /merge-pdf jwt=session-token", "PUT /merge-pdf/completion jwt=session-token"),
            requests,
        )
        activity.pause().stop().destroy()
    }
}

/** Robolectric cannot render a PDF, so every file has one empty page. */
@Implements(PdfRenderer::class)
class OnePagePdfRendererShadow {
    @Implementation fun __constructor__(descriptor: ParcelFileDescriptor) {}

    @Implementation fun getPageCount(): Int = 1

    @Implementation fun openPage(index: Int): PdfRenderer.Page = Shadow.newInstanceOf(PdfRenderer.Page::class.java)

    @Implementation fun close() {}
}

@Implements(PdfRenderer.Page::class)
class OnePagePdfPageShadow {
    @Implementation fun getWidth(): Int = 200

    @Implementation fun getHeight(): Int = 300

    @Implementation fun render(bitmap: Bitmap, clip: Rect?, matrix: Matrix?, mode: Int) {}

    @Implementation fun close() {}
}
