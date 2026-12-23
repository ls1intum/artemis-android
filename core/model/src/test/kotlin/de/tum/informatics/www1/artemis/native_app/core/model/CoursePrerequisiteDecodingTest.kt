package de.tum.informatics.www1.artemis.native_app.core.model

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class CoursePrerequisiteDecodingTest {

    // The flags of the JsonProvider in core:data that matter here.
    @OptIn(ExperimentalSerializationApi::class)
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Test
    fun `reads the prerequisites of a course that is available for enrollment`() {
        val course = json.decodeFromString<Course>(
            """
            {"id": 1, "title": "Algorithms", "prerequisites": [
                {"id": 7, "title": "Programming", "description": "**Java**", "taxonomy": "APPLY",
                 "softDueDate": "2026-10-01T10:00:00Z", "masteryThreshold": 80, "optional": false, "type": "prerequisite"},
                {"id": 8, "title": "Maths", "description": null, "masteryThreshold": 100, "optional": true, "type": "prerequisite"}
            ]}
            """
        )

        assertEquals(
            listOf(
                CoursePrerequisite(id = 7L, title = "Programming", description = "**Java**"),
                CoursePrerequisite(id = 8L, title = "Maths")
            ),
            course.prerequisites
        )
    }

    @Test
    fun `a course without prerequisites has an empty list`() {
        assertEquals(emptyList<CoursePrerequisite>(), json.decodeFromString<Course>("""{"id": 1}""").prerequisites)
    }
}
