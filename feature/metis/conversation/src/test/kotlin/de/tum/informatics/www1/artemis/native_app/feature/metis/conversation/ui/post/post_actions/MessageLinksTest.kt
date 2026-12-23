package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric, because Linkify needs Android
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class MessageLinksTest {

    private val serverUrl = "https://artemis.tum.de/"

    private fun find(markdown: String): List<String> = MessageLinks.find(markdown, serverUrl, 1)

    @Test
    fun `an autolink is listed`() {
        assertEquals(listOf("https://example.com/a"), find("See <https://example.com/a>"))
    }

    @Test
    fun `a markdown link is listed with its url, not its label`() {
        assertEquals(
            listOf("https://developer.android.com/guide"),
            find("Read [the guide](https://developer.android.com/guide) first")
        )
    }

    @Test
    fun `a markdown link with parentheses in its url is listed in full`() {
        assertEquals(
            listOf("https://en.wikipedia.org/wiki/Foo_(bar)"),
            find("[Foo](https://en.wikipedia.org/wiki/Foo_(bar))")
        )
    }

    @Test
    fun `a bare url is listed as Linkify finds it`() {
        assertEquals(listOf("https://example.com/x"), find("see https://example.com/x now"))
    }

    // Linkify keeps the full stop in the path, so rendering links the same url
    @Test
    fun `a bare url at the end of a sentence is listed as rendering links it`() {
        assertEquals(listOf("https://example.com/page."), find("Visit https://example.com/page."))
    }

    @Test
    fun `a bare domain is listed, because rendering makes it tappable`() {
        assertEquals(listOf("http://example.com"), find("go to example.com today"))
    }

    @Test
    fun `a url in a code span is not listed`() {
        assertEquals(emptyList<String>(), find("Run `curl https://example.com/code` now"))
    }

    @Test
    fun `a url in a fenced or an indented code block is not listed`() {
        assertEquals(
            emptyList<String>(),
            find("```\nhttps://example.com/fenced\n```\n\n    https://example.com/indented\n")
        )
    }

    @Test
    fun `a link that appears twice is listed once`() {
        assertEquals(
            listOf("https://a.example.com/x"),
            find("https://a.example.com/x and <https://a.example.com/x> and [again](https://a.example.com/x)")
        )
    }

    @Test
    fun `at most five links are listed, in order of appearance`() {
        val markdown = (1..7).joinToString(separator = " ") { "https://example.com/$it" }

        assertEquals((1..5).map { "https://example.com/$it" }, find(markdown))
    }

    @Test
    fun `uploaded files and images are not listed`() {
        assertEquals(
            emptyList<String>(),
            find("[notes.pdf](/api/core/files/attachments/1/notes.pdf) ![image.png](/api/core/files/markdown/image.png)")
        )
    }

    @Test
    fun `lecture attachments are not listed`() {
        assertEquals(
            emptyList<String>(),
            find("[attachment]slides.pdf(attachments/lecture/1/slides.pdf)[/attachment]")
        )
    }

    // Rendering shows these file names as the labels of in-app links, so Linkify does not turn them into links
    @Test
    fun `file names of lecture attachment, unit and slide references are not listed`() {
        assertEquals(
            emptyList<String>(),
            find(
                "[attachment]README.md(attachments/lecture/1/README.md)[/attachment] " +
                    "[lecture-unit]main.py(attachment-unit/8/main.py)[/lecture-unit] [slide]README.md(#42)[/slide]"
            )
        )
    }

    @Test
    fun `uploaded files are not listed although rendering links them to the server`() {
        assertEquals(
            listOf("https://example.com/a"),
            find(
                "[notes.pdf](/api/core/files/attachments/1/notes.pdf) [old.pdf](/api/files/old.pdf) " +
                    "https://example.com/a"
            )
        )
    }

    @Test
    fun `a url in strikethrough is listed without the tildes`() {
        assertEquals(listOf("https://a.com/x"), find("~~https://a.com/x~~"))
    }

    @Test
    fun `a url in a table cell is listed`() {
        assertEquals(listOf("https://a.com/t"), find("| Site |\n| --- |\n| https://a.com/t |"))
    }

    @Test
    fun `the links of html anchors are listed`() {
        assertEquals(
            listOf("https://a.com/inline", "https://a.com/block"),
            find("See <a href=\"https://a.com/inline\">this</a>\n\n<div><a href='https://a.com/block'>that</a></div>")
        )
    }

    @Test
    fun `a link whose url is escaped in the markdown keeps its place in the order`() {
        val markdown = "[x](https://a.com/a\\_b) [y](https://a.com/?a=1&amp;b=2) " +
            (1..5).joinToString(separator = " ") { "https://example.com/$it" }

        assertEquals(
            listOf(
                "https://a.com/a_b",
                "https://a.com/?a=1&b=2",
                "https://example.com/1",
                "https://example.com/2",
                "https://example.com/3"
            ),
            find(markdown)
        )
    }

    @Test
    fun `without a server url no reference is listed`() {
        assertEquals(
            listOf("https://example.com/a"),
            MessageLinks.find(
                "[programming]Sort(/courses/1/exercises/2)[/programming] [channel]general(5)[/channel] " +
                    "[notes.pdf](/api/core/files/a/notes.pdf) https://example.com/a",
                "",
                1
            )
        )
    }

    @Test
    fun `links other than http and https are not listed`() {
        assertEquals(emptyList<String>(), find("Write to <mailto:someone@example.com>"))
    }

    @Test
    fun `references are listed with their web links in order of appearance with external links`() {
        assertEquals(
            listOf(
                "https://example.com/before",
                "https://artemis.tum.de/courses/1/exercises/2",
                "https://artemis.tum.de/courses/1/communication?conversationId=5",
                "https://example.com/after"
            ),
            find(
                "https://example.com/before [programming]Sort(/courses/1/exercises/2)[/programming] " +
                        "[channel]general(5)[/channel] https://example.com/after"
            )
        )
    }

    @Test
    fun `a url is shortened to host and path`() {
        assertEquals("example.com/a/b", MessageLinks.shorten("https://example.com/a/b?x=1#y"))
    }
}
