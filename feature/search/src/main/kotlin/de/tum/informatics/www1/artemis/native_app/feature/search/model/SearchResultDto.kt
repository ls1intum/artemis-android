package de.tum.informatics.www1.artemis.native_app.feature.search.model

import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * One row of the global search, as returned by `GET api/search`.
 *
 * The server sends a different set of metadata per type; [SearchResultMetadata] holds the union, so every field is
 * optional.
 */
@Serializable
data class SearchResultDto(
    val id: String? = null,
    val type: String? = null,
    val title: String? = null,
    val description: String? = null,
    val badge: String? = null,
    val metadata: SearchResultMetadata? = null
) {
    val resultType: SearchResultType
        get() = SearchResultType.fromApiType(type)

    /**
     * Only these types can be opened in the app; others (exams, courses, messages) are hidden. So are the exercises of
     * an exam, which can only be opened within the exam.
     */
    val isDisplayable: Boolean
        get() = resultType in DISPLAYABLE_TYPES && metadata?.examId == null

    /**
     * Where a tap on this result leads, or null if the result lacks what is needed to open it.
     */
    val target: SearchResultTarget?
        get() {
            val courseId = metadata?.courseId ?: return null
            val entityId = id?.toLongOrNull()
            return when (resultType) {
                SearchResultType.Exercise -> entityId?.let { SearchResultTarget.Exercise(courseId, it) }
                SearchResultType.Lecture,
                SearchResultType.LectureUnit -> (metadata.lectureId ?: entityId)?.let {
                    SearchResultTarget.Lecture(courseId, it)
                }
                SearchResultType.Faq -> SearchResultTarget.Faq(courseId)
                SearchResultType.Channel -> entityId?.let { SearchResultTarget.Conversation(courseId, it) }
                else -> null
            }
        }
}

// Top level rather than in a private companion object: the serialization plugin places serializer() in the
// companion, and a private companion cannot be reached when the serializer is looked up by reflection.
internal val DISPLAYABLE_TYPES = listOf(
    SearchResultType.Exercise,
    SearchResultType.Lecture,
    SearchResultType.Faq,
    SearchResultType.Channel,
    SearchResultType.LectureUnit
)

@Serializable
data class SearchResultMetadata(
    val courseId: Long? = null,
    val courseName: String? = null,
    val dueDate: String? = null,
    val releaseDate: String? = null,
    val points: Double? = null,
    val difficulty: String? = null,
    val lectureId: Long? = null,
    val examId: Long? = null,
    val unitType: String? = null,
    val startDate: String? = null,
    val endDate: String? = null
) {
    val dueDateInstant: Instant?
        get() = parseDate(dueDate)

    val startDateInstant: Instant?
        get() = parseDate(startDate)

    private fun parseDate(value: String?): Instant? {
        if (value == null) return null
        return try {
            Instant.parse(value)
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}

enum class SearchResultType(val apiType: String) {
    Exercise("exercise"),
    Lecture("lecture"),
    LectureUnit("lecture_unit"),
    Exam("exam"),
    Faq("faq"),
    Channel("channel"),
    Course("course"),
    Post("post"),
    AnswerPost("answer_post"),
    Unknown("unknown");

    companion object {
        fun fromApiType(type: String?): SearchResultType = entries.firstOrNull { it.apiType == type } ?: Unknown
    }
}

/**
 * The screen a search result opens.
 */
sealed interface SearchResultTarget {
    val courseId: Long

    data class Exercise(override val courseId: Long, val exerciseId: Long) : SearchResultTarget

    data class Lecture(override val courseId: Long, val lectureId: Long) : SearchResultTarget

    /** Opens the FAQ tab of the course, not the single FAQ. */
    data class Faq(override val courseId: Long) : SearchResultTarget

    data class Conversation(override val courseId: Long, val conversationId: Long) : SearchResultTarget
}
