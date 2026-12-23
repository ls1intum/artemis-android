package de.tum.informatics.www1.artemis.native_app.core.ui.share

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class ServerFileTest {

    private val serverUrl = "https://artemis.tum.de/"
    private val files = "https://artemis.tum.de/api/core/files"

    private fun kindOf(url: String, serverUrl: String = this.serverUrl): ServerFile.Kind? = ServerFile.of(url, serverUrl)?.kind

    @Test
    fun `files of conversations, markdown editors and lectures are told apart`() {
        assertEquals(ServerFile.Kind.CONVERSATION_UPLOAD, kindOf("$files/courses/3/conversations/275/photo.png"))
        assertEquals(ServerFile.Kind.MARKDOWN_FILE, kindOf("$files/markdown/a.pdf"))
        assertEquals(ServerFile.Kind.LECTURE_FILE, kindOf("$files/attachments/lectures/1/a.pdf"))
        assertEquals(ServerFile.Kind.LECTURE_FILE, kindOf("$files/attachments/attachment-video-units/8/student/a.pdf?v=2"))
        assertEquals(ServerFile.Kind.LECTURE_FILE, kindOf("$files/courses/3/attachment-video-units/8"))
        assertEquals(ServerFile.Kind.LECTURE_FILE, kindOf("$files/slides/4"))
    }

    @Test
    fun `the paths of older messages are known`() {
        assertEquals(
            ServerFile.Kind.CONVERSATION_UPLOAD,
            kindOf("https://artemis.tum.de/api/files/courses/3/conversations/275/photo.png")
        )
        assertEquals(ServerFile.Kind.MARKDOWN_FILE, kindOf("https://artemis.tum.de/api/files/markdown/a.png"))
    }

    @Test
    fun `a server below a path is supported`() {
        val url = "https://example.org/artemis/api/core/files/markdown/a.png"
        assertEquals(ServerFile.Kind.MARKDOWN_FILE, kindOf(url, "https://example.org/artemis"))
        assertNull(kindOf("https://example.org/api/core/files/markdown/a.png", "https://example.org/artemis"))
    }

    @Test
    fun `other endpoints and other files of the server are unknown`() {
        assertNull(kindOf("https://artemis.tum.de/api/core/account"))
        assertNull(kindOf("$files/users/1/profile-pictures/a.png"))
        assertNull(kindOf("$files/courses/3/icons/a.png"))
        assertNull(kindOf("$files/courses/x/conversations/275/a.png"))
        assertNull(kindOf("$files/courses/3/conversations/275/more/a.png"))
        assertNull(kindOf("$files/courses/3/conversations/275/"))
        assertNull(kindOf("$files/markdown/"))
    }

    @Test
    fun `dot segments and encoded slashes cannot lead to another endpoint`() {
        assertNull(kindOf("$files/../account"))
        assertNull(kindOf("$files/markdown/../../account"))
        assertNull(kindOf("$files/markdown/%2e%2e/%2e%2e/account"))
        assertNull(kindOf("$files/markdown/..%2F..%2Faccount"))
        assertNull(kindOf("$files/courses/3/conversations/275/..%5Ca.png"))
    }

    @Test
    fun `the canonical url is the one to request`() {
        assertEquals("$files/markdown/a.png", ServerFile.of("$files/slides/../markdown/a.png", serverUrl)?.url)
    }

    @Test
    fun `files of other origins are unknown`() {
        assertNull(kindOf("https://example.com/api/core/files/markdown/a.png"))
        assertNull(kindOf("http://artemis.tum.de/api/core/files/markdown/a.png"))
        assertNull(kindOf("https://artemis.tum.de:8443/api/core/files/markdown/a.png"))
        assertNull(kindOf("https://artemis.tum.de@example.com/api/core/files/markdown/a.png"))
        assertNull(kindOf("/api/core/files/markdown/a.png"))
        assertNull(kindOf("$files/markdown/a.png", serverUrl = ""))
    }

    @Test
    fun `only an upload to a conversation takes the notice of its surroundings`() {
        for (surroundings in ShareNotice.entries) {
            assertEquals(surroundings, ServerFile("", ServerFile.Kind.CONVERSATION_UPLOAD).shareNotice(surroundings))
            assertEquals(ShareNotice.COPYRIGHT, ServerFile("", ServerFile.Kind.MARKDOWN_FILE).shareNotice(surroundings))
            assertEquals(ShareNotice.COPYRIGHT, ServerFile("", ServerFile.Kind.LECTURE_FILE).shareNotice(surroundings))
        }
    }
}
