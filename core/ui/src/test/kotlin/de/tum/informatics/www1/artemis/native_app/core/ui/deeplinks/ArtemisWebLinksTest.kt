package de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class ArtemisWebLinksTest {

    private val server = "https://artemis.tum.de/"

    @Test
    fun `course link`() {
        assertEquals("https://artemis.tum.de/courses/3", ArtemisWebLinks.course(server, 3))
    }

    @Test
    fun `exercise link`() {
        assertEquals("https://artemis.tum.de/courses/3/exercises/12", ArtemisWebLinks.exercise(server, 3, 12))
    }

    @Test
    fun `lecture link`() {
        assertEquals("https://artemis.tum.de/courses/3/lectures/7", ArtemisWebLinks.lecture(server, 3, 7))
    }

    @Test
    fun `faq link`() {
        assertEquals("https://artemis.tum.de/courses/3/faq?faqId=5", ArtemisWebLinks.faq(server, 3, 5))
    }

    @Test
    fun `conversation link`() {
        assertEquals(
            "https://artemis.tum.de/courses/3/communication?conversationId=275",
            ArtemisWebLinks.conversation(server, 3, 275)
        )
    }

    @Test
    fun `post link equals the link of the server's new post notification`() {
        assertEquals(
            "https://artemis.tum.de/courses/3/communication?conversationId=275&focusPostId=51",
            ArtemisWebLinks.post(server, 3, 275, 51)
        )
    }

    @Test
    fun `answer link equals the link of the server's new answer notification`() {
        assertEquals(
            "https://artemis.tum.de/courses/3/communication?conversationId=275&focusPostId=51" +
                "&openThreadOnFocus=1&messageId=51&focusReplyId=60",
            ArtemisWebLinks.answer(server, 3, 275, 51, 60)
        )
    }

    @Test
    fun `server url without trailing slash gives the same link`() {
        assertEquals("https://artemis.tum.de/courses/3", ArtemisWebLinks.course("https://artemis.tum.de", 3))
    }

    @Test
    fun `server url with a path keeps the path`() {
        assertEquals(
            "https://example.org/artemis/courses/3/exercises/12",
            ArtemisWebLinks.exercise("https://example.org/artemis/", 3, 12)
        )
        assertEquals(
            "https://example.org/artemis/courses/3/exercises/12",
            ArtemisWebLinks.exercise("https://example.org/artemis", 3, 12)
        )
    }

    @Test
    fun `relative path is joined without a double slash`() {
        assertEquals(
            "https://artemis.tum.de/api/core/files/a.png",
            ArtemisWebLinks.relativePath(server, "/api/core/files/a.png")
        )
        assertEquals(
            "https://artemis.tum.de/api/core/files/a.png",
            ArtemisWebLinks.relativePath("https://artemis.tum.de", "/api/core/files/a.png")
        )
    }
}
