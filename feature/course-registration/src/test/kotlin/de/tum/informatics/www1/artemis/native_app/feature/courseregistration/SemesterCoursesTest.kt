package de.tum.informatics.www1.artemis.native_app.feature.courseregistration

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SemesterCoursesTest {

    @Test
    fun `the newest semester comes first and courses without a semester come last`() {
        val semesters = listOf("SS24", "", "WS24/25", "Archive", "WS2025/26", " ", "ss 25", "WS23/24")

        val groups = SemesterCourses.group(
            semesters.mapIndexed { index, semester -> Course(id = index.toLong(), semester = semester) }
        )

        assertEquals(
            listOf("WS2025/26", "ss 25", "WS24/25", "SS24", "WS23/24", "Archive", ""),
            groups.map { it.semester }
        )
        assertEquals(2, groups.last().courses.size)
    }

    @Test
    fun `the courses of a semester are sorted by title`() {
        val titles = listOf("beta", "Alpha 10", "Alpha 2")

        val groups = SemesterCourses.group(
            titles.mapIndexed { index, title -> Course(id = index.toLong(), title = title, semester = "SS25") }
        )

        assertEquals(listOf("Alpha 2", "Alpha 10", "beta"), groups.single().courses.map { it.title })
    }
}
