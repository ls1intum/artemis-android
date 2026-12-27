package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Category(UnitTest::class)
class CourseFailedContentTest {

    private val previous = Course(id = 1, faqEnabled = true, irisEnabled = true)

    @Test
    fun `the tabs of the course stay if they could not be loaded again`() {
        val course = Course(id = 1, failedContent = setOf(Course.Content.AVAILABLE_TABS))
            .withFailedContentFrom(previous)

        assertTrue(course.faqEnabled)
        assertTrue(course.irisEnabled)
        assertEquals(emptySet(), course.failedContent)
    }

    @Test
    fun `loaded tabs replace the previous ones`() {
        val course = Course(id = 1).withFailedContentFrom(previous)

        assertFalse(course.faqEnabled)
        assertFalse(course.irisEnabled)
    }
}
