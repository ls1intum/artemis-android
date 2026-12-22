package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.CourseNotificationPage
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.decodeNotifications
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO

internal object CourseNotificationFixtures {

    val json = JsonProvider().applicationJsonConfiguration

    const val COURSE_ID = 7L

    /**
     * Trimmed from a real GET api/notification/courses/7?page=0&size=20 response of Artemis 10 (develop): every
     * notification carries `payload` and the deprecated flat `parameters`.
     */
    val artemis10Page = """
        {"content":[
          {"notificationType":"newPostNotification","notificationId":501,"courseId":7,
           "creationDate":"2026-12-16T09:12:44.183101Z","category":"COMMUNICATION","courseTitle":"Patterns in SE",
           "payload":{"postId":90037,"postMarkdownContent":"Is the **deadline** tomorrow?","channelId":12,
             "channelName":"tech-support","channelType":"channel","authorName":"Ada Lovelace","authorId":44,"authorIsBot":false},
           "status":"UNSEEN","relativeWebAppUrl":"/courses/7/communication?conversationId=12",
           "parameters":{"postId":90037,"postMarkdownContent":"Is the **deadline** tomorrow?","channelId":12,
             "channelName":"tech-support","channelType":"channel","authorName":"Ada Lovelace","authorId":44,
             "authorIsBot":false,"courseTitle":"Patterns in SE","courseIconUrl":null}},
          {"notificationType":"newExerciseNotification","notificationId":502,"courseId":7,
           "creationDate":"2026-12-15T17:00:00Z","category":"GENERAL","courseTitle":"Patterns in SE",
           "payload":{"exerciseId":3301,"exerciseTitle":"Strategy Pattern","difficulty":"MEDIUM",
             "releaseDate":"2026-12-15T17:00:00Z","dueDate":"2026-12-22T17:00:00Z","numberOfPoints":10},
           "status":"SEEN","relativeWebAppUrl":"/courses/7/exercises/3301",
           "parameters":{"exerciseId":3301,"exerciseTitle":"Strategy Pattern","difficulty":"MEDIUM",
             "releaseDate":"2026-12-15T17:00:00Z","dueDate":"2026-12-22T17:00:00Z","numberOfPoints":10,
             "courseTitle":"Patterns in SE","courseIconUrl":null}},
          {"notificationType":"irisResponseNeedsReviewNotification","notificationId":503,"courseId":7,
           "creationDate":"2026-12-15T12:00:00Z","category":"IRIS_REVIEW","courseTitle":"Patterns in SE",
           "payload":{"sessionId":12},"status":"UNSEEN"}
        ],"pageNumber":0,"pageSize":20,"totalElements":3,"totalPages":1}
    """.trimIndent()

    /**
     * The shape of servers before Artemis 10: only the flat `parameters`, with every value as a string,
     * as the push notifications carry them.
     */
    val artemis9Page = """
        {"content":[
          {"notificationType":"newAnswerNotification","notificationId":601,"courseId":7,
           "creationDate":"2026-12-16T09:12:44.183101099Z[Etc/UTC]","category":"COMMUNICATION","status":"UNSEEN",
           "parameters":{"courseTitle":"Patterns in SE","postMarkdownContent":"Question","postId":"90037","channelId":"12",
             "replyMarkdownContent":"Answer with `code`","replyAuthorName":"Alan Turing","replyAuthorId":"45","replyId":"90040",
             "channelName":"tech-support"}}
        ],"pageNumber":0,"pageSize":20,"totalElements":1,"totalPages":1}
    """.trimIndent()

    fun decodeResponse(page: String): NetworkResponse<List<CourseNotificationDTO>> =
        json.decodeFromString<CourseNotificationPage>(page).decodeNotifications(json)

    fun decode(page: String): List<CourseNotificationDTO> = decodeResponse(page).orThrow()

    fun notification(
        notificationId: Long,
        type: String,
        category: String,
        parameters: String = "{}"
    ): CourseNotificationDTO = decode(
        """
        {"content":[{"notificationType":"$type","notificationId":$notificationId,"courseId":$COURSE_ID,
          "creationDate":"2026-12-16T09:00:00Z","category":"$category","status":"UNSEEN",
          "courseTitle":"Patterns in SE","payload":$parameters}]}
        """.trimIndent()
    ).single()
}
