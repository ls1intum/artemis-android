package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
class ArtemisShareLinkTest {

    private val serverUrl = "https://artemis.example/"

    private fun parse(text: String, serverUrl: String = this.serverUrl) = ArtemisShareLink.parse(text, serverUrl)

    @Test
    fun `an exercise url of the server becomes an exercise target`() {
        val target = ArtemisShareLink.Target.Exercise(courseId = 1, exerciseId = 5)
        assertEquals(target, parse("https://artemis.example/courses/1/exercises/5"))
        assertEquals(target, parse("https://artemis.example/courses/1/exercises/5/"))
        assertEquals(target, parse("  https://ARTEMIS.example:443/courses/1/exercises/5\n"))
        assertEquals(target, parse("https://artemis.example/courses/1/exercises/5", "https://artemis.example"))
    }

    @Test
    fun `a lecture url of the server becomes a lecture target`() {
        val target = ArtemisShareLink.Target.Lecture(courseId = 1, lectureId = 7)
        assertEquals(target, parse("https://artemis.example/courses/1/lectures/7"))
        assertEquals(target, parse("https://artemis.example/courses/1/lectures/7/"))
    }

    @Test
    fun `an faq url with only its id becomes an faq target`() {
        val target = ArtemisShareLink.Target.Faq(courseId = 1, faqId = 3)
        assertEquals(target, parse("https://artemis.example/courses/1/faq?faqId=3"))
        assertEquals(target, parse("https://artemis.example/courses/1/faq/?faqId=3"))
        assertNull(parse("https://artemis.example/courses/1/faq"))
        assertNull(parse("https://artemis.example/courses/1/faq?faqid=3"))
        assertNull(parse("https://artemis.example/courses/1/faq?faqId="))
        assertNull(parse("https://artemis.example/courses/1/faq?faqId"))
    }

    @Test
    fun `a communication or messages url with a conversation id becomes a channel target`() {
        val target = ArtemisShareLink.Target.Channel(courseId = 1, conversationId = 9)
        assertEquals(target, parse("https://artemis.example/courses/1/communication?conversationId=9"))
        assertEquals(target, parse("https://artemis.example/courses/1/messages?conversationId=9"))
        assertEquals(target, parse("https://artemis.example/courses/1/communication/?conversationId=9"))
        assertNull(parse("https://artemis.example/courses/1/communication"))
        assertNull(parse("https://artemis.example/courses/1/messages"))
    }

    @Test
    fun `a url of another host, scheme, port or below another path is no target`() {
        assertNull(parse("https://other.example/courses/1/exercises/5"))
        assertNull(parse("https://artemis.example.evil/courses/1/exercises/5"))
        assertNull(parse("https://sub.artemis.example/courses/1/exercises/5"))
        assertNull(parse("http://artemis.example/courses/1/exercises/5"))
        assertNull(parse("https://artemis.example:8443/courses/1/exercises/5"))
        assertNull(parse("https://artemis.example/other/courses/1/exercises/5"))
        assertNull(parse("artemis.example/courses/1/exercises/5"))
        assertNull(parse("artemis://courses/1/exercises/5"))
        assertNull(parse("/courses/1/exercises/5"))
    }

    @Test
    fun `a url with a sub-path, an unknown or repeated parameter or a fragment is no target`() {
        assertNull(parse("https://artemis.example/courses/1/exercises/5/participations/2"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5//"))
        assertNull(parse("https://artemis.example/courses//1/exercises/5"))
        assertNull(parse("https://artemis.example/courses/1/exercises"))
        assertNull(parse("https://artemis.example/courses/1"))
        assertNull(parse("https://artemis.example/courses/1/exams/5"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5?tab=1"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5?"))
        assertNull(parse("https://artemis.example/courses/1/lectures/7?lectureUnitId=8"))
        assertNull(parse("https://artemis.example/courses/1/faq?faqId=3&faqId=4"))
        assertNull(parse("https://artemis.example/courses/1/faq?faqId=3&other=4"))
        assertNull(parse("https://artemis.example/courses/1/communication?conversationId=9&messageId=4"))
        assertNull(parse("https://artemis.example/courses/1/communication?conversationId=9&conversationId=9"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5#top"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5#"))
        assertNull(parse("https://user@artemis.example/courses/1/exercises/5"))
        assertNull(parse("https://artemis.example/Courses/1/exercises/5"))
        assertNull(parse("https://artemis.example/courses/1/%65xercises/5"))
    }

    @Test
    fun `text around the url is no target`() {
        assertNull(parse("See https://artemis.example/courses/1/exercises/5"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5 please"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5\nhttps://artemis.example/courses/1/exercises/6"))
        assertNull(parse(""))
    }

    @Test
    fun `ids that are not positive, too long or overflow are no target`() {
        assertNull(parse("https://artemis.example/courses/0/exercises/5"))
        assertNull(parse("https://artemis.example/courses/1/exercises/0"))
        assertNull(parse("https://artemis.example/courses/1/exercises/-5"))
        assertNull(parse("https://artemis.example/courses/1/exercises/+5"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5a"))
        assertNull(parse("https://artemis.example/courses/1/exercises/12345678901234567890"))
        assertNull(parse("https://artemis.example/courses/1/exercises/9999999999999999999"))
        assertNull(parse("https://artemis.example/courses/1/faq?faqId=0"))
        assertNull(parse("https://artemis.example/courses/1/communication?conversationId=-9"))
        assertEquals(
            ArtemisShareLink.Target.Exercise(courseId = 1, exerciseId = Long.MAX_VALUE),
            parse("https://artemis.example/courses/1/exercises/9223372036854775807")
        )
    }

    @Test
    fun `a server url with a path only matches below that path`() {
        val server = "https://example.org/artemis/"
        assertEquals(
            ArtemisShareLink.Target.Lecture(courseId = 1, lectureId = 7),
            parse("https://example.org/artemis/courses/1/lectures/7", server)
        )
        assertEquals(
            ArtemisShareLink.Target.Lecture(courseId = 1, lectureId = 7),
            parse("https://example.org/artemis/courses/1/lectures/7", "https://example.org/artemis")
        )
        assertNull(parse("https://example.org/courses/1/lectures/7", server))
        assertNull(parse("https://example.org/artemis2/courses/1/lectures/7", server))
        assertNull(parse("https://example.org/other/artemis/courses/1/lectures/7", server))
    }

    @Test
    fun `a malformed url is no target`() {
        assertNull(parse("https://artemis.example/courses/1/exercises/5%"))
        assertNull(parse("https://artemis.example/courses/1/exercises/<5>"))
        assertNull(parse("https://[artemis.example/courses/1/exercises/5"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5", "not a url"))
        assertNull(parse("https://artemis.example/courses/1/exercises/5", ""))
    }
}
