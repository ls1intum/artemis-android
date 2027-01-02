package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model

import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CommunicationPostTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CommunicationPostTarget.Companion.MESSAGE_NEW_REPLY
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CourseTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.ExerciseTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.IrisChatTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.LectureTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.NotificationTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.UnknownNotificationTarget

/**
 * Utility class to generate notification targets directly from courseNotificationDTO
 * instead of relying on a separate target field.
 */
object NotificationTargetGenerator {

    /**
     * Generates a CommunicationPostTarget from courseNotificationDTO for communication notifications
     */
    fun generateCommunicationTarget(courseNotificationDTO: CourseNotificationDTO): CommunicationPostTarget {
        val params = courseNotificationDTO.parameters

        // For channel-related notifications, we might not have postId or channelId
        val postId = when (courseNotificationDTO.notificationType) {
            StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION -> -1L
            StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
            StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION -> 0L
            // Replies and mentions target the root post of the thread, the reply itself cannot be opened directly.
            else -> params.postId ?: 0L
        }

        val conversationId = when (courseNotificationDTO.notificationType) {
            StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
            StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION -> 0L
            else -> params.channelId ?: 0L
        }

        val message = when (courseNotificationDTO.notificationType) {
            ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION -> MESSAGE_NEW_REPLY
            // A mention can be part of a post or of a reply. Only a reply has a replyId.
            ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION ->
                if ((params.replyId ?: 0L) > 0L) MESSAGE_NEW_REPLY else CommunicationPostTarget.MESSAGE_NEW_MESSAGE
            else -> CommunicationPostTarget.MESSAGE_NEW_MESSAGE
        }

        return CommunicationPostTarget(
            message = message,
            entity = "message",
            postId = postId,
            courseId = courseNotificationDTO.courseId,
            conversationId = conversationId
        )
    }

    /**
     * Generates an ExerciseTarget from courseNotificationDTO for exercise notifications
     */
    fun generateExerciseTarget(courseNotificationDTO: CourseNotificationDTO): ExerciseTarget {
        val params = courseNotificationDTO.parameters
        return ExerciseTarget(
            exerciseId = params.exerciseId ?: 0L,
            courseId = courseNotificationDTO.courseId
        )
    }

    /**
     * Generates the target of an attachment change with the precedence of the server: exercise, lecture, course.
     */
    fun generateAttachmentChangedTarget(courseNotificationDTO: CourseNotificationDTO): NotificationTarget {
        val params = courseNotificationDTO.parameters
        val exerciseId = params.exerciseId
        val lectureId = params.lectureId
        return if (exerciseId != null) {
            ExerciseTarget(exerciseId = exerciseId, courseId = courseNotificationDTO.courseId)
        } else if (lectureId != null) {
            LectureTarget(courseId = courseNotificationDTO.courseId, lectureId = lectureId)
        } else {
            CourseTarget(courseId = courseNotificationDTO.courseId)
        }
    }

    /**
     * Notifications about exercises that can belong to an exam open their exercise. The app cannot open an exam, so for
     * an exam exercise (or a notification without exercise) the course is opened instead.
     */
    fun generateExerciseOrCourseTarget(courseNotificationDTO: CourseNotificationDTO): NotificationTarget {
        val params = courseNotificationDTO.parameters
        val exerciseId = params.exerciseId
        return if (exerciseId != null && params.examId == null) {
            ExerciseTarget(exerciseId = exerciseId, courseId = courseNotificationDTO.courseId)
        } else {
            CourseTarget(courseId = courseNotificationDTO.courseId)
        }
    }

    /**
     * Generates the appropriate NotificationTarget based on the notification type
     */
    fun generateTarget(courseNotificationDTO: CourseNotificationDTO): NotificationTarget {
        return when (courseNotificationDTO.notificationType) {
            StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
            StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION,
            StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
            StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION,
            ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION,
            ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION -> generateCommunicationTarget(
                courseNotificationDTO
            )

            GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION,
            GeneralNotificationType.NEW_EXERCISE_NOTIFICATION,
            GeneralNotificationType.EXERCISE_OPEN_FOR_PRACTICE_NOTIFICATION -> generateExerciseTarget(
                courseNotificationDTO
            )

            GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION -> generateAttachmentChangedTarget(
                courseNotificationDTO
            )

            GeneralNotificationType.TUTORIAL_GROUP_ASSIGNED_NOTIFICATION,
            GeneralNotificationType.TUTORIAL_GROUP_UNASSIGNED_NOTIFICATION,
            GeneralNotificationType.REGISTERED_TO_TUTORIAL_GROUP_NOTIFICATION,
            GeneralNotificationType.DEREGISTERED_FROM_TUTORIAL_GROUP_NOTIFICATION,
            GeneralNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION,
            GeneralNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION,
            GeneralNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION -> CourseTarget(
                courseId = courseNotificationDTO.courseId
            )

            GeneralNotificationType.EXERCISE_ASSESSED_NOTIFICATION,
            GeneralNotificationType.EXERCISE_UPDATED_NOTIFICATION,
            GeneralNotificationType.NEW_MANUAL_FEEDBACK_REQUEST_NOTIFICATION,
            GeneralNotificationType.PLAGIARISM_CASE_VERDICT_NOTIFICATION,
            GeneralNotificationType.NEW_PLAGIARISM_CASE_NOTIFICATION,
            GeneralNotificationType.NEW_CPC_PLAGIARISM_CASE_NOTIFICATION,
            GeneralNotificationType.PROGRAMMING_BUILD_RUN_UPDATE_NOTIFICATION,
            GeneralNotificationType.PROGRAMMING_TEST_CASES_CHANGED_NOTIFICATION,
            GeneralNotificationType.DUPLICATE_TEST_CASE_NOTIFICATION -> generateExerciseOrCourseTarget(
                courseNotificationDTO
            )
         
            GeneralNotificationType.IRIS_RESPONSE_NOTIFICATION -> {
                val sessionId = courseNotificationDTO.parameters.sessionId
                if (sessionId == null) {
                    CourseTarget(courseId = courseNotificationDTO.courseId)
                } else {
                    IrisChatTarget(courseId = courseNotificationDTO.courseId, sessionId = sessionId)
                }
            }

            else -> UnknownNotificationTarget
        }
    }

    /**
     * Generates a target string for backward compatibility with existing code
     */
    fun generateTargetString(courseNotificationDTO: CourseNotificationDTO): String {
        val target = generateTarget(courseNotificationDTO)
        return when (target) {
            is CommunicationPostTarget -> {
                if (target.message == MESSAGE_NEW_REPLY) {
                    """
                    {
                        "message": "new-reply",
                        "entity": "message", 
                        "mainPage": "courses",
                        "id": ${target.postId},
                        "course": ${target.courseId},
                        "conversation": ${target.conversationId}
                    }
                    """.trimIndent()
                } else {
                    """
                    {
                        "message": "new-message",
                        "entity": "message", 
                        "mainPage": "courses",
                        "id": ${target.postId},
                        "course": ${target.courseId},
                        "conversation": ${target.conversationId}
                    }
                    """.trimIndent()
                }
            }

            is ExerciseTarget -> """
            {
                "id": ${target.exerciseId},
                "course": ${target.courseId}
            }
            """.trimIndent()

            else -> "{}"
        }
    }
}