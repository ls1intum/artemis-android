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
