package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Representation of a single course.
 */
@Serializable
data class Course(
    val id: Long? = 0,
    val title: String = "",
    val shortName: String = "",
    val description: String = "",
    @SerialName("courseIcon") val courseIconPath: String? = null,
    val exercises: List<Exercise> = emptyList(),
    val lectures: List<Lecture> = emptyList(),
    val semester: String = "",
    val enrollmentConfirmationMessage: String = "",
    val prerequisites: List<CoursePrerequisite> = emptyList(),
    val accuracyOfScores: Float = 1f,
    val courseInformationSharingConfiguration: CourseInformationSharingConfiguration = CourseInformationSharingConfiguration.DISABLED,
    val color: String? = null,
    val testCourse: Boolean = false,
    val courseInformationSharingMessagingCodeOfConduct: String = "",
    /**
     * Not sent by the server. Artemis 10 answers tab availability from
     * "courses/{courseId}/available-tabs" instead of carrying flags on the course, so this is filled
     * in by [de.tum.informatics.www1.artemis.native_app.core.data.service.network.CourseService.getCourseWithContent].
     *
     * Note that it no longer means "the FAQ feature is switched on" but "there is at least one
     * accepted FAQ", which is what the server computes for that tab. The app only ever asks for
     * accepted FAQs, so the two agree on what is worth showing.
     */
    val faqEnabled: Boolean = false,
    val irisEnabled: Boolean = false,
    /**
     * Not sent by the server. The parts of the course that could not be loaded, so that an empty list is not mistaken
     * for a course without exercises or lectures.
     */
    @Transient val failedContent: Set<Content> = emptySet(),
) {
    enum class Content {
        AVAILABLE_TABS,
        EXERCISES,
        LECTURES
    }

    /**
     * @return this course with the parts that could not be loaded taken from [previous], as far as it has them.
     */
    fun withFailedContentFrom(previous: Course): Course {
        val recovered = failedContent - previous.failedContent

        return copy(
            exercises = if (Content.EXERCISES in recovered) previous.exercises else exercises,
            lectures = if (Content.LECTURES in recovered) previous.lectures else lectures,
            faqEnabled = if (Content.AVAILABLE_TABS in recovered) previous.faqEnabled else faqEnabled,
            irisEnabled = if (Content.AVAILABLE_TABS in recovered) previous.irisEnabled else irisEnabled,
            failedContent = failedContent - recovered
        )
    }

    enum class CourseInformationSharingConfiguration(val supportsMessaging: Boolean) {
        COMMUNICATION_AND_MESSAGING(true),
        COMMUNICATION_ONLY(false),
        MESSAGING_ONLY(true),
        DISABLED(false)
    }
}
