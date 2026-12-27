package de.tum.informatics.www1.artemis.native_app.core.model.account

import de.tum.informatics.www1.artemis.native_app.core.model.Course
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

@Serializable
open class Account(
    override val activated: Boolean = false,
    override val authorities: List<AccountAuthority> = emptyList(),
    @SerialName("login")
    override val username: String? = null,
    override val email: String? = null,
    override val name: String? = "",
    override val internal: Boolean = true,
    override val firstName: String = "",
    override val lastName: String = "",
    override val langKey: String = "en",
    override val imageUrl: String? = null,
    override val id: Long = 0L,
    /**
     * The roles this account holds per course. Artemis 10 replaced the course group names the client
     * used to match against the account's groups with this list.
     */
    val courseRoles: List<CourseAccessRights> = emptyList(),
    /**
     * Null until the user has decided, and for a decision this version of the app does not know.
     */
    val selectedLLMUsage: AiSelectionDecision? = null,
    val selectedLLMUsageTimestamp: Instant? = null
) : BaseAccount {

    val hasCustomProfilePicture: Boolean
        get() = imageUrl != null

    fun isAtLeastTutorInCourse(course: Course): Boolean = isAtLeastTutorInCourse(course.id)

    /**
     * The id is enough to answer this, so a caller that already knows which course it is looking at
     * does not have to load the course first.
     */
    fun isAtLeastTutorInCourse(courseId: Long?): Boolean =
        hasCourseRoleAtLeast(courseId, CourseRole.TEACHING_ASSISTANT)

    private fun hasCourseRoleAtLeast(courseId: Long?, minimum: CourseRole): Boolean {
        if (hasAnyAuthorityDirect(ADMIN_AUTHORITIES)) return true
        if (courseId == null) return false

        return courseRoles
            .firstOrNull { it.courseId == courseId }
            ?.roles
            .orEmpty()
            .any { it.isAtLeast(minimum) }
    }

    private fun hasAnyAuthorityDirect(authorities: List<AccountAuthority>): Boolean {
        return this.authorities.any { it in authorities }
    }
}

/**
 * Both count as an administrator on the server, and the internal admin holds ROLE_SUPER_ADMIN
 * rather than ROLE_ADMIN.
 *
 * Kept out of a companion object: kotlinx serialization looks the generated serializer up through
 * the companion reflectively, and a private one makes that lookup fail with an IllegalAccessException
 * wherever the serializer is not resolved at compile time.
 */
private val ADMIN_AUTHORITIES = listOf(
    AccountAuthority.ROLE_ADMIN,
    AccountAuthority.ROLE_SUPER_ADMIN
)
