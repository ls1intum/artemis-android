package de.tum.informatics.www1.artemis.native_app.feature.search

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultTarget
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.time.Instant

@Category(UnitTest::class)
class SearchResultDtoTest {

    private val json = JsonProvider().applicationJsonConfiguration

    private fun decode(body: String): SearchResultDto = json.decodeFromString(body)

    @Test
    fun `exercise opens the exercise and carries due date and points`() {
        val result = decode(
            """
            {"id":"12","type":"exercise","title":"Sorting","badge":"Programming",
             "metadata":{"courseId":3,"courseName":"EIST","dueDate":"2026-12-24T18:00:00Z","points":10.0,"difficulty":"EASY"}}
            """
        )

        assertEquals(SearchResultType.Exercise, result.resultType)
        assertTrue(result.isDisplayable)
        assertEquals(SearchResultTarget.Exercise(courseId = 3, exerciseId = 12), result.target)
        assertEquals(Instant.parse("2026-12-24T18:00:00Z"), result.metadata?.dueDateInstant)
        assertEquals(10.0, result.metadata?.points)
    }

    @Test
    fun `an exercise of an exam is not displayed`() {
        val result = decode("""{"id":"12","type":"exercise","metadata":{"courseId":3,"examId":5}}""")

        assertFalse(result.isDisplayable)
    }

    @Test
    fun `lecture opens the lecture`() {
        val result = decode("""{"id":"7","type":"lecture","metadata":{"courseId":3,"startDate":"2026-10-01T08:00:00Z"}}""")

        assertEquals(SearchResultTarget.Lecture(courseId = 3, lectureId = 7), result.target)
        assertEquals(Instant.parse("2026-10-01T08:00:00Z"), result.metadata?.startDateInstant)
    }

    @Test
    fun `lecture unit opens its lecture, not a lecture with the unit's id`() {
        val result = decode("""{"id":"99","type":"lecture_unit","metadata":{"courseId":3,"lectureId":7,"unitType":"attachment"}}""")

        assertTrue(result.isDisplayable)
        assertEquals(SearchResultTarget.Lecture(courseId = 3, lectureId = 7), result.target)
    }

    @Test
    fun `faq opens the faq tab of its course`() {
        val result = decode("""{"id":"5","type":"faq","metadata":{"courseId":4,"faqState":"ACCEPTED"}}""")

        assertTrue(result.isDisplayable)
        assertEquals(SearchResultTarget.Faq(courseId = 4), result.target)
    }

    @Test
    fun `channel opens the conversation`() {
        val result = decode("""{"id":"21","type":"channel","metadata":{"courseId":4,"isPublic":true,"isCourseWide":true}}""")

        assertTrue(result.isDisplayable)
        assertEquals(SearchResultTarget.Conversation(courseId = 4, conversationId = 21), result.target)
    }

    @Test
    fun `posts, exams and unknown types are not displayed`() {
        val post = decode("""{"id":"1","type":"post","metadata":{"courseId":4,"channelId":21}}""")
        val exam = decode("""{"id":"2","type":"exam","metadata":{"courseId":4}}""")
        val unknown = decode("""{"id":"3","type":"something_new"}""")

        assertFalse(post.isDisplayable)
        assertFalse(exam.isDisplayable)
        assertEquals(SearchResultType.Unknown, unknown.resultType)
        assertFalse(unknown.isDisplayable)
        assertNull(post.target)
    }

    @Test
    fun `a result without course or with an unparsable id leads nowhere`() {
        val withoutCourse = decode("""{"id":"12","type":"exercise","metadata":{}}""")
        val unparsableId = decode("""{"id":"abc","type":"exercise","metadata":{"courseId":3}}""")

        assertNull(withoutCourse.target)
        assertNull(unparsableId.target)
    }

    @Test
    fun `an unparsable date is ignored`() {
        val result = decode("""{"id":"12","type":"exercise","metadata":{"courseId":3,"dueDate":"tomorrow"}}""")

        assertNull(result.metadata?.dueDateInstant)
    }
}
