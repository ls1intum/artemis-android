package de.tum.informatics.www1.artemis.native_app.core.ui.share

import android.content.Context
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.MarkdownLinkResolverImpl
import de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest
import io.noties.markwon.LinkResolver
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A PDF that is opened by a link in a text carries the notice of the place that shows the text. */
@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class PdfLinkShareNoticeTest {

    @get:Rule
    val compose = createComposeRule()

    private val files = "https://artemis.tum.de/api/core/files"
    private val upload = "$files/courses/3/conversations/275/notes.pdf"

    private var surroundings by mutableStateOf(ShareNotice.NONE)
    private var opened: MediaPageRequest? = null
    private lateinit var resolver: LinkResolver

    private val linkOpener = object : LinkOpener {
        override fun openLink(url: String) {}

        override fun openMediaPage(request: MediaPageRequest): Boolean {
            opened = request
            return true
        }
    }

    private val contextProvider = object : ArtemisContextProvider {
        override val stateFlow = MutableStateFlow<ArtemisContext>(
            ArtemisContextImpl.LoggedIn("https://artemis.tum.de", "token", "user")
        )

        override fun setCourseId(courseId: Long) {}

        override fun clearCourseId() {}
    }

    @Test
    fun `an upload follows its surroundings, also when they change`() {
        setContent()

        assertEquals(ShareNotice.NONE, noticeOf(upload))
        surroundings = ShareNotice.PRIVATE_CONVERSATION
        assertEquals(ShareNotice.PRIVATE_CONVERSATION, noticeOf(upload))
        surroundings = ShareNotice.COPYRIGHT
        assertEquals(ShareNotice.COPYRIGHT, noticeOf(upload))
    }

    @Test
    fun `files of lectures and FAQs are course material everywhere`() {
        setContent()

        for (notice in ShareNotice.entries) {
            surroundings = notice
            assertEquals(ShareNotice.COPYRIGHT, noticeOf("$files/attachments/lectures/1/slides.pdf"))
            assertEquals(ShareNotice.COPYRIGHT, noticeOf("$files/markdown/faq.pdf"))
        }
    }

    @Test
    fun `a pdf of another server follows its surroundings`() {
        setContent()
        surroundings = ShareNotice.PRIVATE_CONVERSATION

        assertEquals(ShareNotice.PRIVATE_CONVERSATION, noticeOf("https://example.com/paper.pdf"))
    }

    private fun setContent() {
        compose.setContent {
            CompositionLocalProvider(
                LocalArtemisContextProvider provides contextProvider,
                LocalLinkOpener provides linkOpener,
                LocalShareNotice provides surroundings
            ) {
                resolver = MarkdownLinkResolverImpl().rememberMarkdownLinkResolver()
            }
        }
    }

    private fun noticeOf(url: String): ShareNotice {
        opened = null
        compose.runOnIdle { resolver.resolve(View(ApplicationProvider.getApplicationContext<Context>()), url) }
        return opened!!.shareNotice
    }
}
