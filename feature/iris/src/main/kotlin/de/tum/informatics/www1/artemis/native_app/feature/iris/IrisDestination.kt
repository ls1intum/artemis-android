package de.tum.informatics.www1.artemis.native_app.feature.iris

/**
 * Something in the course that a chat refers to.
 */
sealed interface IrisDestination {
    data class Exercise(val exerciseId: Long) : IrisDestination

    data class Lecture(val courseId: Long, val lectureId: Long) : IrisDestination

    /**
     * @property page in the slides the user can see, null to open the unit.
     */
    data class LectureUnit(
        val courseId: Long,
        val lectureId: Long,
        val lectureUnitId: Long,
        val page: Int?
    ) : IrisDestination

    /**
     * @property number counts all slides, also those that are hidden from the user.
     */
    data class Slide(val courseId: Long, val lectureUnitId: Long, val number: Int) : IrisDestination
}
