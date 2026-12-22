package de.tum.informatics.www1.artemis.native_app.feature.push

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTOExtractor
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPriorityClass
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.sortKey
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationHandlerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.GeneralNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.NotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * Every general notification type the server can push must lead to a visible notification: Hermes sends Android
 * pushes with high FCM priority, and FCM deprioritises apps whose high-priority messages show nothing.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class GeneralNotificationDisplayTest {

    private companion object {
        const val SUPPORTED_VERSION = 1
        const val EXERCISE_TITLE = "Sorting Algorithms"
        const val LECTURE_TITLE = "Lecture 3"
        const val GROUP_TITLE = "Group 7"
    }

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val generalNotificationManager = generalNotificationManager(context)

    private val parameters = CourseNotificationParameters(
        courseTitle = "Introduction to Informatics",
        exerciseId = 9L,
        exerciseTitle = EXERCISE_TITLE,
        exerciseType = "programming",
        attachmentName = "slides.pdf",
        exerciseOrLectureName = LECTURE_TITLE,
        groupTitle = GROUP_TITLE,
        moderatorName = "Jane Tutor"
    )

    @Before
    fun setUp() {
        mockkObject(NotificationTargetManager)
        every { NotificationTargetManager.buildOnClickIntent(any(), any()) } returns
            PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    }

    /**
     * The summaries remember recent posts and cancels for a few seconds, not across tests.
     */
    @Before
    fun forgetRecentGroupChanges() = CommunicationNotificationSummary.forgetRecent()

    @After
    fun tearDown() {
        unmockkObject(NotificationTargetManager)
    }

    @Test
    fun `every general notification type is shown with its content`() {
        GeneralNotificationType.entries.forEach { type ->
            notificationManager().cancelAll()

            generalNotificationManager.popBlocking(notification(type))

            // The summary of the group of the course is posted with it.
            val shown = notificationManager().activeNotifications
                .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            assertEquals(1, shown.size, "Expected exactly one notification for $type")
            val text = shown.single().notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
            assert(text.contains(expectedContent(type))) { "Text of $type does not contain ${expectedContent(type)}: $text" }
        }
    }

    @Test
    fun `a general notification of an unknown type shows the outdated app notification`() {
        val knownPayload = Json.encodeToJsonElement(
            GeneralArtemisNotification.serializer(),
            notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
        ).jsonObject
        val courseNotification = knownPayload.getValue("courseNotificationDTO").jsonObject
        val unknownPayload = JsonObject(
            knownPayload + ("courseNotificationDTO" to JsonObject(courseNotification + ("notificationType" to JsonPrimitive("someFutureNotification"))))
        )
        val handler = PushNotificationHandlerImpl(
            context,
            NotificationManagerImpl(generalNotificationManager, mockk<CommunicationNotificationManager>()),
            SUPPORTED_VERSION
        )

        handler.handleServerPushNotification(unknownPayload.toString(), receivedScope = null)

        val shown = notificationManager().activeNotifications.single().notification
        assertEquals(
            context.getString(R.string.push_notification_unknown_title),
            shown.extras.getCharSequence(Notification.EXTRA_TITLE).toString()
        )
    }

    @Test
    fun `plagiarism and duplicate test notifications provide the placeholders their texts use`() {
        val plagiarismPlaceholders = listOf("Introduction to Informatics", "programming", EXERCISE_TITLE)
        listOf(
            GeneralNotificationType.NEW_PLAGIARISM_CASE_NOTIFICATION,
            GeneralNotificationType.NEW_CPC_PLAGIARISM_CASE_NOTIFICATION,
            GeneralNotificationType.PLAGIARISM_CASE_VERDICT_NOTIFICATION
        ).forEach { type ->
            assertEquals(plagiarismPlaceholders, CourseNotificationDTOExtractor.extractNotificationPlaceholders(dto(type)), "$type")
        }
        assertEquals(
            listOf("Introduction to Informatics", EXERCISE_TITLE),
            CourseNotificationDTOExtractor.extractNotificationPlaceholders(dto(GeneralNotificationType.DUPLICATE_TEST_CASE_NOTIFICATION))
        )
    }

    private fun expectedContent(type: GeneralNotificationType): String = when (type) {
        GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION -> LECTURE_TITLE
        GeneralNotificationType.TUTORIAL_GROUP_ASSIGNED_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_UNASSIGNED_NOTIFICATION,
        GeneralNotificationType.REGISTERED_TO_TUTORIAL_GROUP_NOTIFICATION,
        GeneralNotificationType.DEREGISTERED_FROM_TUTORIAL_GROUP_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION -> GROUP_TITLE
        else -> EXERCISE_TITLE
    }

    private fun notificationManager(): NotificationManager = context.getSystemService(NotificationManager::class.java)

    private fun notification(type: GeneralNotificationType) = GeneralArtemisNotification(
        courseNotificationDTO = dto(type),
        version = SUPPORTED_VERSION
    )

    private fun dto(type: GeneralNotificationType) = CourseNotificationDTO(
        notificationType = type,
        notificationId = 1L,
        courseId = 3L,
        creationDate = Clock.System.now(),
        category = NotificationCategory.GENERAL,
        parameters = parameters,
        status = NotificationStatus.UNSEEN
    )

    @Test
    fun `a general notification is in the group of its course, below its conversations, with the whole text`() {
        notificationManager().cancelAll()

        generalNotificationManager.popBlocking(notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION))

        val (summaries, children) = notificationManager().activeNotifications
            .partition { it.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0 }
        val child = children.single().notification
        assertEquals("communication_course_3", child.group)
        assertEquals(NotificationPriorityClass.OTHER.sortKey, child.sortKey)
        assertEquals(
            child.extras.getCharSequence(Notification.EXTRA_TEXT).toString(),
            child.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
        )
        val summary = summaries.single().notification
        assertEquals("communication_course_3", summary.group)
        assertEquals("Introduction to Informatics", summary.extras.getString(Notification.EXTRA_SUB_TEXT))
    }

    @Test
    fun `the lock screen version of a general notification shows only its kind`() {
        notificationManager().cancelAll()

        generalNotificationManager.popBlocking(notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION))

        val child = notificationManager().activeNotifications
            .single { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.notification
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, child.visibility)
        val public = assertNotNull(child.publicVersion)
        assertEquals("Exercise Released", public.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertNull(public.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertNull(public.getLargeIcon())
    }

    @Test
    fun `an exercise notification expires at its due date`() {
        notificationManager().cancelAll()

        generalNotificationManager.popBlocking(
            GeneralArtemisNotification(
                courseNotificationDTO = dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
                    .copy(parameters = parameters.copy(dueDate = (Clock.System.now() + 2.hours).toString())),
                version = SUPPORTED_VERSION
            )
        )

        val child = notificationManager().activeNotifications
            .single { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.notification
        // Computed right before posting, a little less than two hours.
        assert(child.timeoutAfter in (2.hours - 1.minutes).inWholeMilliseconds..2.hours.inWholeMilliseconds) { "${child.timeoutAfter}" }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a general notification shows the icon of its course`() {
        notificationManager().cancelAll()
        val requested = mutableListOf<String>()
        val manager = generalNotificationManager(
            context,
            notificationImages = NotificationImages { path ->
                requested += path
                Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            }
        )

        manager.popBlocking(
            GeneralArtemisNotification(
                courseNotificationDTO = dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
                    .copy(parameters = parameters.copy(courseIconUrl = "/api/core/files/course/icons/3/icon.png")),
                version = SUPPORTED_VERSION
            )
        )

        assertEquals(listOf("/api/core/files/course/icons/3/icon.png"), requested)
        val child = notificationManager().activeNotifications
            .single { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.notification
        val icon = assertNotNull(child.getLargeIcon()?.loadDrawable(context)).toBitmap(64, 64)
        // Cut to a circle: red in the centre, transparent in the corner.
        assertEquals(Color.RED, icon.getPixel(32, 32))
        assertEquals(Color.TRANSPARENT, icon.getPixel(0, 0))
        // Not on the lock screen.
        assertNull(child.publicVersion?.getLargeIcon())
    }

    @Test
    fun `a general notification without course icon shows the app icon`() {
        notificationManager().cancelAll()
        var requested = false
        val manager = generalNotificationManager(context, notificationImages = NotificationImages { requested = true; null })

        manager.popBlocking(notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION))

        assertEquals(false, requested)
        val child = notificationManager().activeNotifications
            .single { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.notification
        assertNotNull(child.getLargeIcon())
    }

    @Test
    fun `a general notification that is not admitted is not shown`() {
        notificationManager().cancelAll()
        val manager = generalNotificationManager(
            context,
            communicationNotificationManager = mockk(relaxed = true) {
                coEvery { postUnderAdmittedScope(any(), any()) } returns false
            }
        )

        manager.popBlocking(notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION))

        assertEquals(0, notificationManager().activeNotifications.size)
    }

    @Test
    fun `a general notification without course title stands on its own`() {
        notificationManager().cancelAll()

        generalNotificationManager.popBlocking(
            GeneralArtemisNotification(
                courseNotificationDTO = dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
                    .copy(parameters = parameters.copy(courseTitle = null)),
                version = SUPPORTED_VERSION
            )
        )

        val shown = notificationManager().activeNotifications.single()
        assertNull(shown.notification.group)

        // Marking it as read removes it, also without a group.
        val markAsRead = shadowOf(shown.notification.actions.single { it.title.toString() == "Mark as read" }.actionIntent).savedIntent
        assertEquals(shown.id, markAsRead.getIntExtra("notification_id", 0))
        CommunicationNotificationSummary.removeChild(
            context,
            markAsRead.getLongExtra("course_id", 0),
            markAsRead.getIntExtra("notification_id", 0),
            ActiveNotificationsProvider.system(context)
        )
        assertEquals(0, notificationManager().activeNotifications.size)
    }
}
