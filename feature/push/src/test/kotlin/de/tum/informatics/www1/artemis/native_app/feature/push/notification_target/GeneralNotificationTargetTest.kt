package de.tum.informatics.www1.artemis.native_app.feature.push.notification_target

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationTargetGenerator
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.UnknownNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CourseTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.ExerciseTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.LectureTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.GeneralNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import org.junit.Before
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * A tap on a general notification opens the screen the notification is about, and unknown types show the
 * outdated-app notification.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class GeneralNotificationTargetTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val courseId = 3L

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /**
     * The session the notifications are received for.
     */
    private val token: SessionToken = runBlocking { sessions.login() }.token

    private val tutorialGroupTypes = listOf(
        GeneralNotificationType.TUTORIAL_GROUP_ASSIGNED_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_UNASSIGNED_NOTIFICATION,
        GeneralNotificationType.REGISTERED_TO_TUTORIAL_GROUP_NOTIFICATION,
        GeneralNotificationType.DEREGISTERED_FROM_TUTORIAL_GROUP_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION
    )

    private val exerciseOrCourseTypes = listOf(
        GeneralNotificationType.PLAGIARISM_CASE_VERDICT_NOTIFICATION,
        GeneralNotificationType.NEW_PLAGIARISM_CASE_NOTIFICATION,
        GeneralNotificationType.NEW_CPC_PLAGIARISM_CASE_NOTIFICATION,
        GeneralNotificationType.PROGRAMMING_BUILD_RUN_UPDATE_NOTIFICATION,
        GeneralNotificationType.PROGRAMMING_TEST_CASES_CHANGED_NOTIFICATION,
        GeneralNotificationType.DUPLICATE_TEST_CASE_NOTIFICATION,
        GeneralNotificationType.EXERCISE_ASSESSED_NOTIFICATION,
        GeneralNotificationType.EXERCISE_UPDATED_NOTIFICATION,
        GeneralNotificationType.NEW_MANUAL_FEEDBACK_REQUEST_NOTIFICATION
    )

    private fun notification(
        type: NotificationType,
        parameters: CourseNotificationParameters = CourseNotificationParameters(),
        category: NotificationCategory = NotificationCategory.GENERAL
    ) = GeneralArtemisNotification(
        version = 2,
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = type,
            notificationId = 1L,
            courseId = courseId,
            creationDate = Clock.System.now(),
            category = category,
            flatParameters = parameters,
            status = NotificationStatus.UNSEEN
        )
    )

    private fun assertOpens(expectedDeeplink: String, notification: GeneralArtemisNotification) {
        val intent = shadowOf(NotificationTargetManager.buildOnClickIntent(context, token, notification)).savedIntent
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(Uri.parse(expectedDeeplink), intent.data)
        assertEquals(context.packageName, intent.component?.packageName)
        assertEquals(
            "de.tum.informatics.www1.artemis.native_app.android.ui.MainActivity",
            intent.component?.className
        )
    }

    private fun postedNotificationCount(): Int {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return shadowOf(notificationManager).allNotifications.size
    }

    /**
     * The summaries remember recent posts and cancels for a few seconds, not across tests.
     */
    @Before
    fun forgetRecentGroupChanges() = CommunicationNotificationSummary.forgetAll()

    @Test
    fun `an answer of Iris opens its chat`() {
        assertOpens(
            "artemis://courses/3/iris?sessionId=12",
            notification(GeneralNotificationType.IRIS_RESPONSE_NOTIFICATION, CourseNotificationParameters(sessionId = 12))
        )
    }

    @Test
    fun `an answer of Iris without a chat opens the course`() {
        val target = NotificationTargetGenerator.generateTarget(
            notification(GeneralNotificationType.IRIS_RESPONSE_NOTIFICATION).courseNotificationDTO
        )

        assertEquals(CourseTarget(courseId = courseId), target)
    }

    @Test
    fun `attachment change of an exercise targets the exercise`() {
        val target = NotificationTargetGenerator.generateTarget(
            notification(
                GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION,
                CourseNotificationParameters(exerciseId = 7, lectureId = 9)
            ).courseNotificationDTO
        )

        assertEquals(ExerciseTarget(exerciseId = 7, courseId = courseId), target)
    }

    @Test
    fun `attachment change of a lecture targets the lecture`() {
        val target = NotificationTargetGenerator.generateTarget(
            notification(
                GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION,
                CourseNotificationParameters(lectureId = 9)
            ).courseNotificationDTO
        )

        assertEquals(LectureTarget(courseId = courseId, lectureId = 9), target)
    }

    @Test
    fun `attachment change without exercise and lecture targets the course`() {
        val target = NotificationTargetGenerator.generateTarget(
            notification(GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION).courseNotificationDTO
        )

        assertEquals(CourseTarget(courseId = courseId), target)
    }

    @Test
    fun `tutorial group notifications target the course`() {
        tutorialGroupTypes.forEach { type ->
            val target = NotificationTargetGenerator.generateTarget(notification(type).courseNotificationDTO)

            assertEquals(CourseTarget(courseId = courseId), target, type.name)
        }
    }

    @Test
    fun `notifications of a course exercise target the exercise`() {
        exerciseOrCourseTypes.forEach { type ->
            val target = NotificationTargetGenerator.generateTarget(
                notification(type, CourseNotificationParameters(exerciseId = 7)).courseNotificationDTO
            )

            assertEquals(ExerciseTarget(exerciseId = 7, courseId = courseId), target, type.name)
        }
    }

    @Test
    fun `notifications of an exam exercise or without exercise target the course`() {
        exerciseOrCourseTypes.forEach { type ->
            listOf(
                CourseNotificationParameters(exerciseId = 7, examId = 5),
                CourseNotificationParameters()
            ).forEach { parameters ->
                val target = NotificationTargetGenerator.generateTarget(notification(type, parameters).courseNotificationDTO)

                assertEquals(CourseTarget(courseId = courseId), target, "${type.name} $parameters")
            }
        }
    }

    @Test
    fun `tap on a plagiarism case verdict opens the exercise in the app`() {
        assertOpens(
            "artemis://courses/3/exercises/7",
            notification(GeneralNotificationType.PLAGIARISM_CASE_VERDICT_NOTIFICATION, CourseNotificationParameters(exerciseId = 7))
        )
    }

    @Test
    fun `tap on the assessment of an exam exercise opens the course in the app`() {
        assertOpens(
            "artemis://courses/3",
            notification(GeneralNotificationType.EXERCISE_ASSESSED_NOTIFICATION, CourseNotificationParameters(exerciseId = 7, examId = 5))
        )
    }

    @Test
    fun `tap on an exercise notification opens the exercise in the app`() {
        assertOpens(
            "artemis://courses/3/exercises/7",
            notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION, CourseNotificationParameters(exerciseId = 7))
        )
    }

    @Test
    fun `tap on a quiz start notification opens the quiz participation in the app`() {
        assertOpens(
            "artemis://quiz_participation/3/7",
            notification(GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION, CourseNotificationParameters(exerciseId = 7))
        )
    }

    @Test
    fun `tap on an attachment change of a lecture opens the lecture in the app`() {
        assertOpens(
            "artemis://courses/3/lectures/9",
            notification(GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION, CourseNotificationParameters(lectureId = 9))
        )
    }

    @Test
    fun `tap on a tutorial group notification opens the course in the app`() {
        assertOpens(
            "artemis://courses/3",
            notification(GeneralNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION)
        )
    }

    @Test
    fun `tap on a communication notification opens the post in the app`() {
        assertOpens(
            "artemis://courses/3/463/51",
            notification(
                StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                CourseNotificationParameters(postId = 51, channelId = 463),
                NotificationCategory.COMMUNICATION
            )
        )
    }

    @Test
    fun `general notification of an unknown type shows the outdated app notification`() = runBlocking {
        GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> null }).popGeneralNotification(
            token,
            notification(UnknownNotificationType)
        )

        assertEquals(1, postedNotificationCount())
    }

    @Test
    fun `general notification of a known type is shown`() = runBlocking {
        GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> null }).popGeneralNotification(
            token,
            notification(GeneralNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION)
        )

        assertEquals(1, postedNotificationCount())
    }
}
