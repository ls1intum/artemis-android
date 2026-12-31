package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ServerFile
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// Robolectric, because Linkify needs Android
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class MessageFilesTest {

    private val serverUrl = "https://artemis.tum.de/"
    private val path = "/api/core/files/courses/3/conversations/275"
    private val files = "https://artemis.tum.de$path"

    private fun find(markdown: String, serverUrl: String = this.serverUrl): List<MessageFile> =
        MessageFiles.find(markdown, serverUrl, 1)

    private fun upload(fileName: String, name: String = fileName, isImage: Boolean = false) =
        MessageFile(ServerFile("$files/$fileName", ServerFile.Kind.CONVERSATION_UPLOAD), name, isImage)

    @Test
    fun `uploaded images, PDFs and other files are listed with their names in order`() {
        assertEquals(
            listOf(upload("1.png", "photo.png", isImage = true), upload("2.pdf", "notes.pdf"), upload("3.zip", "code.zip")),
            find("Look ![photo.png]($path/1.png) and [notes.pdf]($path/2.pdf), https://example.com [code.zip]($path/3.zip)")
        )
    }

    @Test
    fun `a file without a name gets the one of its url`() {
        assertEquals(listOf(upload("1.png", isImage = true)), find("![]($path/1.png)"))
    }

    @Test
    fun `files in html, bare urls and linked images are listed`() {
        assertEquals(listOf(upload("1.pdf", "My notes")), find("See <a href=\"$files/1.pdf\">My notes</a> now"))
        assertEquals(listOf(upload("1.pdf", "Notes")), find("<div><a href=\"$files/1.pdf\">Notes</a></div>"))
        assertEquals(listOf(upload("1.pdf", "My notes")), find("<div><a href=\"$files/1.pdf\"><b>My</b> notes</a></div>"))
        assertEquals(
            listOf(upload("1.pdf"), upload("2.png", isImage = true)),
            find("<div><a href=\"$files/1.pdf\"><img src=\"$files/2.png\"></a></div>")
        )
        assertEquals(listOf(upload("1.png", isImage = true)), find("<img width=\"10\" src=\"$files/1.png\">"))
        assertEquals(listOf(upload("1.png", "Photo", isImage = true)), find("<img src=\"$files/1.png\" alt=\"Photo\">"))
        assertEquals(listOf(upload("1.png", "Photo", isImage = true)), find("<img alt='Photo' src='$files/1.png'/>"))
        assertEquals(listOf(upload("1.pdf")), find("See $files/1.pdf now"))
        assertEquals(listOf(upload("1.png", "photo", isImage = true)), find("[![photo]($path/1.png)](https://example.com)"))
    }

    @Test
    fun `a file that appears twice is listed once`() {
        assertEquals(listOf(upload("1.pdf", "a")), find("[a]($path/1.pdf) [b]($path/1.pdf)"))
    }

    @Test
    fun `a file of a markdown editor is listed, so that it can be shared with the copyright warning`() {
        assertEquals(
            listOf(MessageFile(ServerFile("https://artemis.tum.de/api/core/files/markdown/faq.pdf", ServerFile.Kind.MARKDOWN_FILE), "FAQ", false)),
            find("[FAQ](/api/core/files/markdown/faq.pdf)")
        )
    }

    @Test
    fun `files in code, of lectures and of other servers are not listed`() {
        assertEquals(emptyList<MessageFile>(), find("`![photo.png]($path/1.png)`"))
        assertEquals(emptyList<MessageFile>(), find("```\n$files/1.png\n```"))
        assertEquals(emptyList<MessageFile>(), find("[slides.pdf](/api/core/files/attachments/lectures/1/slides.pdf)"))
        assertEquals(emptyList<MessageFile>(), find("[attachment]slides.pdf(attachments/lecture/1/slides.pdf)[/attachment]"))
        assertEquals(emptyList<MessageFile>(), find("![a](https://example.com$path/1.png)"))
    }

    @Test
    fun `without a server url no file is listed`() {
        assertEquals(emptyList<MessageFile>(), find("![photo.png]($path/1.png)", serverUrl = ""))
    }
}
