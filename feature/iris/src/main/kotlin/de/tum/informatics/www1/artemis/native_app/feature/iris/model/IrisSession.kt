package de.tum.informatics.www1.artemis.native_app.feature.iris.model

import kotlin.time.Instant
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What a chat with Iris is about. Every property of this type needs a default, so a mode of a newer server does not
 * make the whole response unreadable.
 */
@Serializable
enum class IrisChatMode {
    @SerialName("COURSE_CHAT")
    Course,

    @SerialName("LECTURE_CHAT")
    Lecture,

    @SerialName("TEXT_EXERCISE_CHAT")
    TextExercise,

    @SerialName("PROGRAMMING_EXERCISE_CHAT")
    ProgrammingExercise,

    @SerialName("TUTOR_SUGGESTION")
    TutorSuggestion,

    @SerialName("UNKNOWN")
    Unknown
}

/**
 * A chat in the overview of a course.
 */
@Serializable
data class IrisSessionSummary(
    val id: Long,
    val title: String? = null,
    val creationDate: Instant,
    val lastActivityDate: Instant? = null,
    val mode: IrisChatMode = IrisChatMode.Unknown,
    val entityId: Long? = null,
    val entityName: String? = null
) {
    val lastUsed: Instant
        get() = lastActivityDate ?: creationDate
}

/**
 * A chat with its messages.
 */
@Serializable
data class IrisSession(
    val id: Long,
    val title: String? = null,
    val creationDate: Instant? = null,
    val mode: IrisChatMode = IrisChatMode.Unknown,
    val entityId: Long? = null,
    val messages: List<IrisMessage> = emptyList(),
    val citationInfo: List<IrisCitationSource> = emptyList()
)

/**
 * The lecture unit an answer of Iris refers to.
 */
@Serializable
data class IrisCitationSource(
    /** The id of the lecture unit. */
    val entityId: Long,
    val lectureId: Long,
    val courseId: Long,
    val lectureTitle: String = "",
    val lectureUnitTitle: String = ""
)

/**
 * The lecture or exercise Iris uses to answer. The chat of a whole course has [IrisChatMode.Course].
 */
@Serializable
data class IrisContext(
    val mode: IrisChatMode,
    val entityId: Long,
    val name: String? = null
) {
    fun isSameAs(other: IrisContext?): Boolean = other != null && mode == other.mode && entityId == other.entityId

    /** False for the whole course. */
    val isSpecific: Boolean
        get() = when (mode) {
            IrisChatMode.Lecture,
            IrisChatMode.TextExercise,
            IrisChatMode.ProgrammingExercise -> true

            IrisChatMode.Course,
            IrisChatMode.TutorSuggestion,
            IrisChatMode.Unknown -> false
        }
}
