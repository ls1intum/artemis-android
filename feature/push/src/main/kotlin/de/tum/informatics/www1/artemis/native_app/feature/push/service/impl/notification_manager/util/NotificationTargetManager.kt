package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ExerciseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.IrisDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.LectureDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationTargetGenerator
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.getNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CommunicationPostTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CourseTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.ExerciseTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.IrisChatTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.LectureTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.MetisTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession

internal object NotificationTargetManager {

    internal const val MAIN_ACTIVITY_CLASS_NAME = "de.tum.informatics.www1.artemis.native_app.android.ui.MainActivity"

    private val MainActivity
        get() = Class.forName(MAIN_ACTIVITY_CLASS_NAME)

    /**
     * @param token the session the notification is posted for, see [NotificationSession].
     * @param configureIntent adds information about the tapped notification to the intent that is opened.
     */
    fun buildOnClickIntent(
        context: Context,
        token: SessionToken,
        notification: ArtemisNotification<*>,
        configureIntent: Intent.() -> Unit = {}
    ): PendingIntent {
        val configureSessionIntent: Intent.() -> Unit = {
            NotificationSession.put(this, token)
            setIdentifier(NotificationSession.identity(token))
            configureIntent()
        }
        try {
            val uriString: String? =
                when (val notificationTarget =
                    NotificationTargetGenerator.generateTarget(notification.courseNotificationDTO)) {
                    is MetisTarget -> getMetisDeeplink(notificationTarget)

                    is ExerciseTarget -> {
                        if (notification.getNotificationType() == GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION) {
                            ExerciseDeeplinks.ToQuizParticipation.inAppLink(
                                notificationTarget.courseId,
                                notificationTarget.exerciseId
                            )
                        } else {
                            ExerciseDeeplinks.ToExercise.inAppLink(
                                notificationTarget.courseId,
                                notificationTarget.exerciseId
                            )
                        }
                    }

                    is LectureTarget -> LectureDeeplinks.ToLecture.inAppLink(
                        notificationTarget.courseId,
                        notificationTarget.lectureId
                    )

                    is IrisChatTarget -> IrisDeeplinks.ToIris.inAppLink(
                        notificationTarget.courseId,
                        notificationTarget.sessionId
                    )

                    is CourseTarget -> CourseDeeplinks.ToCourse.inAppLink(notificationTarget.courseId)

                    else -> null
                }

            return if (uriString != null) {
                getDeeplinkIntent(context, uriString, configureSessionIntent)
            } else buildOpenAppIntent(context, configureSessionIntent)
        } catch (e: Exception) {
            return buildOpenAppIntent(context, configureSessionIntent)
        }
    }

    /**
     * @return whether tapping the notification opens the course anyway, then it needs no action that opens it.
     */
    fun opensCourse(notification: ArtemisNotification<*>): Boolean =
        runCatching { NotificationTargetGenerator.generateTarget(notification.courseNotificationDTO) is CourseTarget }
            .getOrDefault(false)

    /**
     * @param configureIntent adds the session and information about the tapped notification to the intent.
     */
    fun getCourseContentIntent(context: Context, courseId: Long, configureIntent: Intent.() -> Unit): PendingIntent =
        getDeeplinkIntent(context, CourseDeeplinks.ToCourse.inAppLink(courseId), configureIntent)

    /**
     * @return the deep link to open for the target, or null if the app should just be opened.
     */
    internal fun getMetisDeeplink(notificationTarget: MetisTarget): String? {
        return when (notificationTarget) {
            is CommunicationPostTarget -> {
                if (notificationTarget.postId == -1L) {
                    // Opened from the conversation overview of the course, so that back navigates there.
                    CommunicationDeeplinks.ToCourseCommunication.inAppLink(
                        notificationTarget.courseId,
                        notificationTarget.conversationId
                    )
                } else if (notificationTarget.postId == 0L) {
                    // Channel deletion or removal: the conversation is gone, so the course communication is opened.
                    if (notificationTarget.courseId > 0L) {
                        CommunicationDeeplinks.ToCourseCommunication.inAppLink(notificationTarget.courseId)
                    } else {
                        null
                    }
                }
                else {
                    CommunicationDeeplinks.ToPostById.inAppLink(
                        notificationTarget.courseId,
                        notificationTarget.conversationId,
                        notificationTarget.postId
                    )
                }
            }
        }
    }

    /**
     * @param configureIntent adds information about the tapped notification to the intent that is opened.
     */
    fun getMetisContentIntent(
        context: Context,
        notificationTarget: MetisTarget,
        configureIntent: Intent.() -> Unit = {}
    ): PendingIntent {
        val deeplink = getMetisDeeplink(notificationTarget) ?: return buildOpenAppIntent(context, configureIntent)
        return getDeeplinkIntent(context, deeplink, configureIntent)
    }

    /**
     * Opens the communication of the course, used for the summary of the notifications of a course.
     */
    fun getCourseCommunicationContentIntent(context: Context, token: SessionToken, courseId: Long): PendingIntent =
        getDeeplinkIntent(
            context,
            CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId)
        ) {
            CommunicationNotificationTap.putCourse(this, token, courseId)
        }

    private fun getDeeplinkIntent(
        context: Context,
        deeplink: String,
        configureIntent: Intent.() -> Unit = {}
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            Intent(
                Intent.ACTION_VIEW,
                Uri.parse(deeplink)
            )
                // Explicit, so that no other app can receive the tap on the notification.
                .setClassName(context, MAIN_ACTIVITY_CLASS_NAME)
                .apply(configureIntent),
            PendingIntent.FLAG_IMMUTABLE
        )

    fun getCommunicationNotificationTarget(
        courseNotificationDTO: CourseNotificationDTO
    ): CommunicationPostTarget {
        return NotificationTargetGenerator.generateCommunicationTarget(courseNotificationDTO)
    }

    fun CommunicationPostTarget.toJsonString(): String {
        return """
        {
            "message": "new-message",
            "entity": "message", 
            "mainPage": "courses",
            "id": $postId,
            "course": $courseId,
            "conversation": $conversationId
        }
        """.trimIndent()
    }

    private fun buildOpenAppIntent(
        context: Context,
        configureIntent: Intent.() -> Unit = {}
    ): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity).apply(configureIntent),
        PendingIntent.FLAG_IMMUTABLE
    )
}