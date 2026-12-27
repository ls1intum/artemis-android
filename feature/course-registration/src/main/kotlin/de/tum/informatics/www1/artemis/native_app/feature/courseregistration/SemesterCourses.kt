package de.tum.informatics.www1.artemis.native_app.feature.courseregistration

import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.util.CourseUtil

/**
 * @property semester blank for the courses without a semester
 */
data class SemesterCourses(
    val semester: String,
    val courses: List<Course>
) {
    /**
     * Counts the semesters, or null if the name is not like "WS25/26" or "SS25". The winter semester starts after the
     * summer semester of the same year.
     */
    private val halfYear: Int?
        get() {
            val (season, year) = semesterRegex.matchEntire(semester)?.destructured ?: return null
            return year.toInt() * 2 + if (season.equals("WS", ignoreCase = true)) 1 else 0
        }

    companion object {
        private val semesterRegex = Regex("""(WS|SS)\s*(?:20)?(\d{2})(?:/(?:20)?\d{2})?""", RegexOption.IGNORE_CASE)

        /**
         * The newest semester comes first, then the ones with another name, and last the courses without a semester.
         * The courses of a semester are sorted by title.
         */
        fun group(courses: List<Course>): List<SemesterCourses> {
            val byTitle = CourseUtil.createTitleComparator()
            return courses
                .groupBy { it.semester.trim() }
                .map { (semester, courses) -> SemesterCourses(semester, courses.sortedWith(byTitle)) }
                .sortedWith(
                    compareBy<SemesterCourses> { it.semester.isEmpty() }
                        .thenByDescending { it.halfYear ?: Int.MIN_VALUE }
                        .thenBy { it.semester }
                )
        }
    }
}
