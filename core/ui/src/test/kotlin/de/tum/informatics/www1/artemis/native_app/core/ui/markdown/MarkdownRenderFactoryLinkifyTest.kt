package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import android.content.Context
import android.text.Spanned
import android.text.style.URLSpan
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import io.noties.markwon.Markwon
import io.noties.markwon.image.AsyncDrawableSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Automatic links must only be created in plain message text, never in the alt text of an image or in the
 * label of a Markdown link, and phone numbers are not turned into links (as in the web client and on iOS).
 */
@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class MarkdownRenderFactoryLinkifyTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val markwon: Markwon = MarkdownRenderFactory.create(context, imageLoader = null, linkResolver = null)

    private fun Spanned.urls(): List<String> = getSpans(0, length, URLSpan::class.java)
        .sortedBy { getSpanStart(it) }
        .map { it.url }

    private fun Spanned.textOf(span: Any): String = subSequence(getSpanStart(span), getSpanEnd(span)).toString()

    @Test
    fun `image whose name looks like a phone number gets no link`() {
        val rendered = markwon.toMarkdown("![+4915112345678.png](https://a.test/api/core/files/x.png)")

        assertEquals(emptyList<String>(), rendered.urls())
        assertEquals("+4915112345678.png", rendered.toString())
    }

    @Test
    fun `image whose name looks like a web address or an e-mail address gets no link`() {
        val rendered = markwon.toMarkdown(
            "![www.tum.de.png](https://a.test/a.png) " +
                "![max@tum.de.png](https://a.test/b.png) " +
                "![**www.tum.de**](https://a.test/c.png)"
        )

        assertEquals(emptyList<String>(), rendered.urls())
    }

    @Test
    fun `image rendered with an image loader gets an image span but no link`() {
        val imageLoader = ImageLoader.Builder(context).build()
        val imageMarkwon = MarkdownRenderFactory.create(context, imageLoader, linkResolver = null)

        val rendered = imageMarkwon.toMarkdown("![+4915112345678.png](https://a.test/api/core/files/x.png)")

        assertEquals(1, rendered.getSpans(0, rendered.length, AsyncDrawableSpan::class.java).size)
        assertEquals(emptyList<String>(), rendered.urls())
    }

    @Test
    fun `phone number in plain text is not linked`() {
        val rendered = markwon.toMarkdown("ruf +4915112345678 an")

        assertEquals(emptyList<String>(), rendered.urls())
    }

    @Test
    fun `web and e-mail addresses in plain text are still linked`() {
        val rendered = markwon.toMarkdown("see https://www.tum.de and max@tum.de")

        assertEquals(listOf("https://www.tum.de", "mailto:max@tum.de"), rendered.urls())
    }

    @Test
    fun `label of a Markdown link keeps only the explicit destination`() {
        val text = "[www.tum.de](https://example.org) [max@tum.de](https://example.com)"
        val rendered = markwon.toMarkdown(text)
        val spans = rendered.getSpans(0, rendered.length, URLSpan::class.java).sortedBy { rendered.getSpanStart(it) }

        assertEquals(listOf("https://example.org", "https://example.com"), spans.map { it.url })
        assertEquals("www.tum.de", rendered.textOf(spans[0]))
        assertEquals("max@tum.de", rendered.textOf(spans[1]))
    }

    @Test
    fun `linked image keeps its explicit link`() {
        val rendered = markwon.toMarkdown("[![www.tum.de.png](https://a.test/i.png)](https://example.org)")

        assertEquals(listOf("https://example.org"), rendered.urls())
        assertTrue(rendered.toString().contains("www.tum.de.png"))
    }
}
