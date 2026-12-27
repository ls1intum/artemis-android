package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import android.content.Context
import android.text.Spanned
import androidx.test.core.app.ApplicationProvider
import coil.ImageLoader
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import io.noties.markwon.Markwon
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class MarkdownImagePreviewsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val markwon: Markwon = MarkdownRenderFactory.create(
        context = context,
        imageLoader = ImageLoader.Builder(context).build(),
        linkResolver = null
    )

    private fun render(markdown: String): Spanned =
        addImageClickSpans(markwon.toMarkdown(markdown)) {}

    private fun Spanned.imageClickUrls(): List<String> =
        getSpans(0, length, MarkdownImageClickSpan::class.java)
            .sortedBy { getSpanStart(it) }
            .map { it.url }

    @Test
    fun `a web image gets a click span with its url over the image`() {
        val rendered = render("Look ![diagram.png](https://a.test/api/core/files/diagram.png)")

        val span = rendered.getSpans(0, rendered.length, MarkdownImageClickSpan::class.java).single()
        assertEquals("https://a.test/api/core/files/diagram.png", span.url)
        assertEquals("diagram.png", span.description)
        assertEquals(
            "diagram.png",
            rendered.subSequence(rendered.getSpanStart(span), rendered.getSpanEnd(span)).toString()
        )
    }

    @Test
    fun `every image of a message opens its own url`() {
        val rendered = render(
            "![first.png](https://a.test/first.png)\n\n![second.png](https://a.test/second.png)"
        )

        assertEquals(listOf("https://a.test/first.png", "https://a.test/second.png"), rendered.imageClickUrls())
    }

    @Test
    fun `a linked image keeps its link and gets no image click span`() {
        val rendered = render("[![logo.png](https://a.test/logo.png)](https://www.tum.de)")

        assertEquals(emptyList<String>(), rendered.imageClickUrls())
    }

    @Test
    fun `app resource icons get no image click span`() {
        val rendered = render("![]($TYPE_ICON_RESOURCE_PATH${android.R.drawable.ic_menu_info_details})  [Exercise](https://a.test)")

        assertEquals(emptyList<String>(), rendered.imageClickUrls())
    }

    @Test
    fun `text without images is returned unchanged`() {
        val original = markwon.toMarkdown("Plain **text** and https://www.tum.de")

        val rendered = addImageClickSpans(original) {}

        assertEquals(emptyList<String>(), rendered.imageClickUrls())
        assertEquals(original.toString(), rendered.toString())
    }
}
