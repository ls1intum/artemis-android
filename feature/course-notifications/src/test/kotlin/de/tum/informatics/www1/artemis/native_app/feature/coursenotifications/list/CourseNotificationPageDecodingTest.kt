package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.UnknownNotificationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationPageDecodingTest {

    @Test
    fun `reads the payload and the course values of an Artemis 10 page`() {
        val notifications = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)

        assertEquals(listOf(501L, 502L, 503L), notifications.map { it.notificationId })

        val post = notifications[0]
        assertEquals(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, post.notificationType)
        assertEquals(NotificationCategory.COMMUNICATION, post.category)
        assertEquals("Ada Lovelace", post.parameters.authorName)
        assertEquals(90037L, post.parameters.postId)
        assertEquals(12L, post.parameters.channelId)
        assertEquals("Patterns in SE", post.parameters.courseTitle)

        val exercise = notifications[1]
        assertEquals(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION, exercise.notificationType)
        assertEquals(3301L, exercise.parameters.exerciseId)
        assertEquals(10, exercise.parameters.numberOfPoints)
    }

    @Test
    fun `a category and a type this version does not know do not fail the page`() {
        val iris = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)[2]

        assertEquals(UnknownNotificationType, iris.notificationType)
        assertEquals(NotificationCategory.UNKNOWN, iris.category)
    }

    @Test
    fun `reads the flat parameters of servers before Artemis 10`() {
        val answer = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis9Page).single()

        assertEquals(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, answer.notificationType)
        assertEquals("Alan Turing", answer.parameters.replyAuthorName)
        assertEquals("Patterns in SE", answer.parameters.courseTitle)
        assertEquals(90040L, answer.parameters.replyId)
        assertEquals(90037L, answer.parameters.postId)
        assertEquals(12L, answer.parameters.channelId)
    }

    @Test
    fun `a notification without any values is still read`() {
        val notifications = CourseNotificationFixtures.decode(
            """
            {"content":[{"notificationType":"tutorialGroupDeletedNotification","notificationId":9,"courseId":7,
              "creationDate":"2026-12-16T09:00:00Z","category":"GENERAL","status":"ARCHIVED","courseTitle":"SE"}]}
            """.trimIndent()
        )

        assertEquals("SE", notifications.single().parameters.courseTitle)
    }

    @Test
    fun `a notification that cannot be read is skipped and the others are kept`() {
        val notifications = CourseNotificationFixtures.decode(
            """
            {"content":[
              {"notificationType":"newPostNotification","notificationId":1,"courseId":7,"category":"COMMUNICATION"},
              {"notificationType":"newPostNotification","notificationId":2,"courseId":7,
               "creationDate":"2026-12-16T09:00:00Z","category":"COMMUNICATION","status":"SEEN","payload":{}}
            ]}
            """.trimIndent()
        )

        assertEquals(listOf(2L), notifications.map { it.notificationId })
    }

    @Test
    fun `a page without content is an empty list`() {
        val notifications = CourseNotificationFixtures.decode(
            """{"pageNumber":0,"pageSize":20,"totalElements":0,"totalPages":0}"""
        )

        assertEquals(emptyList<Long>(), notifications.map { it.notificationId })
    }

    @Test
    fun `a page where no notification can be read fails`() {
        val response = CourseNotificationFixtures.decodeResponse(
            """
            {"content":[
              {"notificationType":"newPostNotification","notificationId":1,"courseId":7,"category":"COMMUNICATION"},
              {"notificationType":"newPostNotification","notificationId":2,"courseId":7,"category":"COMMUNICATION"}
            ]}
            """.trimIndent()
        )

        assertTrue(response is NetworkResponse.Failure)
    }
}
