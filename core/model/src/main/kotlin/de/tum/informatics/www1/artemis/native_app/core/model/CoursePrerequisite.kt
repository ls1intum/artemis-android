package de.tum.informatics.www1.artemis.native_app.core.model

import kotlinx.serialization.Serializable

/**
 * What students should already know before they enroll in a course.
 */
@Serializable
data class CoursePrerequisite(
    val id: Long = 0L,
    val title: String = "",
    val description: String = ""
)
