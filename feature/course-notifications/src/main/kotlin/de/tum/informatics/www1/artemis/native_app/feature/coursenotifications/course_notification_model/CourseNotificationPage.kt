package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val TAG = "CourseNotificationPage"

/**
 * One page of GET api/notification/courses/{courseId}. Only the first page is loaded, so the paging values
 * of the page are not read.
 *
 * The server leaves out `content` when the course has no notifications.
 * The notifications are kept as json and read one by one with [decodeNotifications], so that a single
 * notification this version cannot read does not take the whole list down.
 */
@Serializable
internal data class CourseNotificationPage(
    val content: List<JsonObject> = emptyList()
)

/**
 * Reads the notifications of the page into the shape the push notifications use.
 *
 * Artemis 10 sends the values of a notification as `payload`, with the course title and icon beside it.
 * Earlier versions send them, together with the course title and icon, as the flat map `parameters`,
 * which is also what the push notifications carry.
 *
 * A notification that cannot be read is skipped. If none of the notifications of a non-empty page can be
 * read, the format has changed and the page fails, so that the list does not claim there are no notifications.
 */
internal fun CourseNotificationPage.decodeNotifications(json: Json): NetworkResponse<List<CourseNotificationDTO>> {
    val notifications = content.mapNotNull { entry ->
        try {
            json.decodeFromJsonElement(CourseNotificationDTO.serializer(), entry.normalized())
        } catch (e: SerializationException) {
            Log.w(TAG, "Skipping a course notification that could not be read", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Skipping a course notification that could not be read", e)
            null
        }
    }

    if (content.isNotEmpty() && notifications.isEmpty()) {
        return NetworkResponse.Failure(
            SerializationException("None of the ${content.size} course notifications could be read")
        )
    }
    return NetworkResponse.Response(notifications)
}

private fun JsonObject.normalized(): JsonObject {
    val values = (this["payload"] as? JsonObject)
        ?: (this["parameters"] as? JsonObject)
        ?: JsonObject(emptyMap())

    val parameters = values.toMutableMap()
    COURSE_VALUES.forEach { key ->
        val value = this[key]
        if (value != null) {
            parameters[key] = value
        }
    }

    val normalized = toMutableMap()
    normalized["parameters"] = JsonObject(parameters)
    normalized["category"] = knownOrUnknown(this["category"], NotificationCategory.entries.map { it.name })
    normalized["status"] = knownOrUnknown(this["status"], NotificationStatus.entries.map { it.name })
    return JsonObject(normalized)
}

private val COURSE_VALUES = listOf("courseTitle", "courseIconUrl")

/**
 * The server knows more categories and states than this version, e.g. IRIS_REVIEW and ARCHIVED.
 */
private fun knownOrUnknown(value: JsonElement?, known: List<String>): JsonPrimitive {
    val name = (value as? JsonPrimitive)?.contentOrNull
    return JsonPrimitive(if (name != null && name in known) name else "UNKNOWN")
}
