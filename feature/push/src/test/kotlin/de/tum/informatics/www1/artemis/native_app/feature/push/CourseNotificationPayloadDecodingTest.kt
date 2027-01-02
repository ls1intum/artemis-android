package de.tum.informatics.www1.artemis.native_app.feature.push

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * An install talks to whichever Artemis version its institution has deployed, so the values of a notification arrive
 * under one of two keys: the flat `parameters` map, which every deployed server still writes into the push body, or
 * the typed `payload` that replaces it once the server no longer has to serve app versions which only read the flat
 * one.
 *
 * Reading only one of them fails quietly rather than loudly. The values decode into a class whose fields are all
 * optional, so a notification read from the key the server did not use still pops, with every placeholder empty.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationPayloadDecodingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private fun decode(body: String): ArtemisNotification<NotificationType> = json.decodeFromString(body)

    @Test
    fun `reads the flat parameters an older server sends`() {
        val notification = decode(
            """
            {"version":1,"courseNotificationDTO":{"notificationType":"newPostNotification","notificationId":1,
             "courseId":42,"creationDate":"2026-09-17T10:00:00Z[Etc/UTC]","category":"COMMUNICATION","status":"UNSEEN",
             "parameters":{"postId":90037,"channelName":"channel","authorName":"Author","courseTitle":"Course Title",
             "courseIconUrl":"icon.url"}}}
            """.trimIndent()
        )

        val values = notification.courseNotificationDTO.parameters
        assertEquals(
            StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            notification.courseNotificationDTO.notificationType
        )
        assertEquals(90037L, values.postId)
        assertEquals("channel", values.channelName)
        assertEquals("Author", values.authorName)
        assertEquals("Course Title", values.courseTitle)
        assertEquals("icon.url", values.courseIconUrl)
    }

    @Test
    fun `reads the typed payload with the shared values beside it`() {
        val notification = decode(
            """
            {"version":2,"courseNotificationDTO":{"notificationType":"newPostNotification","notificationId":1,
             "courseId":42,"creationDate":"2026-09-17T10:00:00Z[Etc/UTC]","category":"COMMUNICATION","status":"UNSEEN",
             "courseTitle":"Course Title","courseIconUrl":"icon.url",
             "payload":{"postId":90037,"channelName":"channel","authorName":"Author"}}}
            """.trimIndent()
        )

        val values = notification.courseNotificationDTO.parameters
        assertEquals(90037L, values.postId)
        assertEquals("channel", values.channelName)
        assertEquals("Author", values.authorName)
        // Not type specific, so the typed shape carries these next to the payload rather than inside it. Every
        // placeholder reads them off the values, which is why they are folded back in.
        assertEquals("Course Title", values.courseTitle)
        assertEquals("icon.url", values.courseIconUrl)
    }

    @Test
    fun `prefers the typed payload when the server sends both`() {
        // What a 10.0 server returns over REST and websocket: the typed payload, and the flat map beside it for app
        // versions that have not migrated.
        val notification = decode(
            """
            {"version":2,"courseNotificationDTO":{"notificationType":"newPostNotification","notificationId":1,
             "courseId":42,"creationDate":"2026-09-17T10:00:00Z[Etc/UTC]","category":"COMMUNICATION","status":"UNSEEN",
             "courseTitle":"Course Title","payload":{"postId":90037,"channelName":"typed"},
             "parameters":{"postId":90037,"channelName":"flat","courseTitle":"Course Title"}}}
            """.trimIndent()
        )

        assertEquals("typed", notification.courseNotificationDTO.parameters.channelName)
    }

    @Test
    fun `reads a notification that carries no values under either key`() {
        val notification = decode(
            """
            {"version":2,"courseNotificationDTO":{"notificationType":"newPostNotification","notificationId":1,
             "courseId":42,"creationDate":"2026-09-17T10:00:00Z[Etc/UTC]","category":"COMMUNICATION","status":"UNSEEN"}}
            """.trimIndent()
        )

        // An empty set of values rather than a failed decode: one malformed notification should cost its own
        // placeholders, not the whole push.
        assertNull(notification.courseNotificationDTO.parameters.postId)
        assertNull(notification.courseNotificationDTO.parameters.courseTitle)
    }
}
