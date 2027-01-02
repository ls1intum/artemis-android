package de.tum.informatics.www1.artemis.native_app.feature.push

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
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
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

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
        const val SESSION_DATES = "24.12.2027 10:00 CET, 31.12.2027 10:00 CET"
        const val IRIS_ANSWER = "Lorem ipsum 100 % %1\$s"
    }

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /**
     * The session the notifications are received for.
     */
    private val token: SessionToken = runBlocking { sessions.login() }.token

    private val generalNotificationManager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> null })

    private val parameters = CourseNotificationParameters(
        courseTitle = "Introduction to Informatics",
        exerciseId = 9L,
        exerciseTitle = EXERCISE_TITLE,
        exerciseType = "programming",
        attachmentName = "slides.pdf",
        exerciseOrLectureName = LECTURE_TITLE,
        groupTitle = GROUP_TITLE,
        moderatorName = "Jane Tutor",
        messagePreview = IRIS_ANSWER,
        chatTitle = "Lorem"
    )

    @Before
    fun setUp() {
        mockkObject(NotificationTargetManager)
        every { NotificationTargetManager.buildOnClickIntent(any(), any(), any()) } returns
            PendingIntent.getActivity(context, 0, Intent(), PendingIntent.FLAG_IMMUTABLE)
    }

    /**
     * The summaries remember recent posts and cancels for a few seconds, not across tests.
     */
    @Before
    fun forgetRecentGroupChanges() = CommunicationNotificationSummary.forgetAll()

    @After
    fun tearDown() {
        unmockkObject(NotificationTargetManager)
    }

    @Test
    fun `every general notification type is shown with its content`() {
        GeneralNotificationType.entries.forEach { type ->
            notificationManager().cancelAll()

            runBlocking { generalNotificationManager.popGeneralNotification(token, notification(type)) }

            // The summary of the group of the course is posted with it.
            val shown = notificationManager().activeNotifications
                .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }
            assertEquals(1, shown.size, "Expected exactly one notification for $type")
            val text = shown.single().notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
            assert(text.contains(expectedContent(type))) { "Text of $type does not contain ${expectedContent(type)}: $text" }
        }
    }

    @Test
    fun `an answer of Iris is titled with its chat`() {
        val parameters = CourseNotificationParameters(messagePreview = IRIS_ANSWER)

        assertEquals("Iris - Lorem", shownTitle(parameters.copy(chatTitle = "Lorem")))
        assertEquals("Iris", shownTitle(parameters))
    }

    @Test
    fun `a session notification names the dates and the reason if there is one`() {
        val parameters = CourseNotificationParameters(groupTitle = GROUP_TITLE, sessionDates = SESSION_DATES)
        val cancelled = GeneralNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION
        val reactivated = GeneralNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION

        assertEquals("Tutorial session cancelled", shownTitle(parameters, cancelled))
        assertEquals("Tutorial group Group 7 does not take place on $SESSION_DATES.", shownText(parameters, cancelled))
        assertEquals(
            "Tutorial group Group 7 does not take place on $SESSION_DATES.",
            shownText(parameters.copy(notificationText = " "), cancelled)
        )
        assertEquals(
            "Tutorial group Group 7 does not take place on $SESSION_DATES: The tutor is ill",
            shownText(parameters.copy(notificationText = "The tutor is ill"), cancelled)
        )
        assertEquals("Tutorial session takes place", shownTitle(parameters, reactivated))
        assertEquals("Tutorial group Group 7 takes place after all on $SESSION_DATES.", shownText(parameters, reactivated))
    }

    @Test
    @Config(qualifiers = "de")
    fun `a session notification is translated to German`() {
        val parameters = CourseNotificationParameters(groupTitle = GROUP_TITLE, sessionDates = SESSION_DATES)
        val cancelled = GeneralNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION
        val reactivated = GeneralNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION

        assertEquals("Übungstermin abgesagt", shownTitle(parameters, cancelled))
        assertEquals("Die Übungsgruppe Group 7 findet am $SESSION_DATES nicht statt.", shownText(parameters, cancelled))
        assertEquals(
            "Die Übungsgruppe Group 7 findet am $SESSION_DATES nicht statt: Krankheit",
            shownText(parameters.copy(notificationText = "Krankheit"), cancelled)
        )
        assertEquals("Übungstermin findet statt", shownTitle(parameters, reactivated))
        assertEquals("Die Übungsgruppe Group 7 findet am $SESSION_DATES doch statt.", shownText(parameters, reactivated))
    }

    private fun shownTitle(
        parameters: CourseNotificationParameters,
        type: GeneralNotificationType = GeneralNotificationType.IRIS_RESPONSE_NOTIFICATION
    ): String = shownExtra(Notification.EXTRA_TITLE, parameters, type)

    private fun shownText(parameters: CourseNotificationParameters, type: GeneralNotificationType): String =
        shownExtra(Notification.EXTRA_TEXT, parameters, type)

    private fun shownExtra(key: String, parameters: CourseNotificationParameters, type: GeneralNotificationType): String {
        notificationManager().cancelAll()
        val notification = GeneralArtemisNotification(
            courseNotificationDTO = dto(type).copy(flatParameters = parameters),
            version = SUPPORTED_VERSION
        )
        runBlocking { generalNotificationManager.popGeneralNotification(token, notification) }
        return notificationManager().activeNotifications.single()
            .notification.extras.getCharSequence(key).toString()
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
            NotificationManagerImpl(generalNotificationManager, mockk<CommunicationNotificationManager>(), sessions.gate)
        )

        handler.handleServerPushNotification(token, unknownPayload.toString())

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
        GeneralNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION,
        GeneralNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION -> GROUP_TITLE
        GeneralNotificationType.IRIS_RESPONSE_NOTIFICATION -> IRIS_ANSWER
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
        flatParameters = parameters,
        status = NotificationStatus.UNSEEN
    )

    @Test
    fun `a general notification is in the group of its course, below its conversations, with the whole text`() = runTest {
        notificationManager().cancelAll()

        generalNotificationManager.popGeneralNotification(token, notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION))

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
    fun `the lock screen version of a general notification shows only its kind`() = runTest {
        val shown = show(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)

        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, shown.visibility)
        val public = assertNotNull(shown.publicVersion)
        assertEquals("Exercise Released", public.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertNull(public.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertNull(public.getLargeIcon())
    }

    @Test
    fun `an exercise notification expires at its due date`() = runTest {
        notificationManager().cancelAll()

        generalNotificationManager.popGeneralNotification(
            token,
            GeneralArtemisNotification(
                courseNotificationDTO = dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
                    .copy(flatParameters = parameters.copy(dueDate = (Clock.System.now() + 2.hours).toString())),
                version = SUPPORTED_VERSION
            )
        )

        val child = notificationManager().activeNotifications
            .single { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.notification
        // Computed right before posting, a little less than two hours.
        assertTrue(child.timeoutAfter in (2.hours - 1.minutes).inWholeMilliseconds..2.hours.inWholeMilliseconds, "${child.timeoutAfter}")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a general notification shows the icon of its course`() = runTest {
        notificationManager().cancelAll()
        val requested = mutableListOf<String>()
        val manager = GeneralNotificationManager(
            context,
            sessions.gate,
            NotificationImages { session, path ->
                assertEquals(token, session)
                requested += path
                Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
            }
        )

        manager.popGeneralNotification(
            token,
            GeneralArtemisNotification(
                courseNotificationDTO = dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
                    .copy(flatParameters = parameters.copy(courseIconUrl = "courses/3/icons/icon.png")),
                version = SUPPORTED_VERSION
            )
        )

        assertEquals(listOf("courses/3/icons/icon.png"), requested)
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
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a general notification is posted before the icon of its course is loaded and updated without an alert`() = runBlocking {
        notificationManager().cancelAll()
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        var loads = 0
        val manager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ ->
            loads += 1
            started.complete(Unit)
            finish.await()
            redIcon()
        })
        val push = launch(Dispatchers.IO) { manager.popGeneralNotification(token, notificationWithIcon()) }
        withTimeout(5_000) { started.await() }

        val first = shownChildren().single()
        assertFalse(isSilent(first.notification))
        assertNotEquals(Color.RED, iconCentre(first.notification))

        finish.complete(Unit)
        push.join()
        withTimeout(5_000) { while (iconCentre(shownChildren().single().notification) != Color.RED) delay(20) }
        val updated = shownChildren().single()
        assertEquals(first.id, updated.id)
        assertEquals(first.notification.`when`, updated.notification.`when`)
        assertTrue(isSilent(updated.notification))

        // The next notification of the course shows the icon right away.
        manager.popGeneralNotification(token, notificationWithIcon())
        val next = shownChildren().single { it.id != first.id }.notification
        assertEquals(1, loads)
        assertFalse(isSilent(next))
        assertEquals(Color.RED, iconCentre(next))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a general notification that is dismissed while its icon is loaded does not come back`() = runBlocking {
        notificationManager().cancelAll()
        val manager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ ->
            notificationManager().cancelAll()
            redIcon()
        })

        manager.popGeneralNotification(token, notificationWithIcon())

        assertEquals(emptyList(), notificationManager().activeNotifications.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a general notification that is marked as read while its icon is loaded does not come back`() = runBlocking {
        notificationManager().cancelAll()
        // The system still lists the notification for a moment after its removal.
        var listed = emptyList<StatusBarNotification>()
        val manager = GeneralNotificationManager(
            context = context,
            sessionGate = sessions.gate,
            notificationImages = NotificationImages { _, _ ->
                listed = notificationManager().activeNotifications.toList()
                CommunicationNotificationSummary.removeChild(context, token, 3L, shownChildren().single().id) { listed }
                redIcon()
            },
            activeNotifications = { listed }
        )

        manager.popGeneralNotification(token, notificationWithIcon())

        assertEquals(emptyList(), shownChildren())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the update with the icon of the course keeps the time at which the notification expires`() = runBlocking {
        notificationManager().cancelAll()
        var first = 0L
        val manager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ ->
            first = shownChildren().single().notification.timeoutAfter
            delay(50)
            redIcon()
        })

        manager.popGeneralNotification(token, notificationWithIcon(dueDate = Clock.System.now() + 2.hours))

        val updated = shownChildren().single().notification
        assertEquals(Color.RED, iconCentre(updated))
        assertTrue(updated.timeoutAfter in 1..first - 50, "$first, then ${updated.timeoutAfter}")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a notification that expires while its icon is loaded is not posted again without its expiry`() = runBlocking {
        notificationManager().cancelAll()
        val dueDate = Clock.System.now() + 1.seconds
        val manager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ ->
            delay(dueDate - Clock.System.now() + 50.milliseconds)
            redIcon()
        })

        manager.popGeneralNotification(token, notificationWithIcon(dueDate))

        // The system of the test does not remove it, it is still the first post.
        assertTrue(shownChildren().single().notification.timeoutAfter > 0)
    }

    private fun redIcon() = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    private fun iconCentre(notification: Notification): Int =
        assertNotNull(notification.getLargeIcon()?.loadDrawable(context)).toBitmap(64, 64).getPixel(32, 32)

    private fun isSilent(notification: Notification): Boolean =
        notification.groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY

    private fun shownChildren() = notificationManager().activeNotifications
        .filter { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }

    private fun notificationWithIcon(dueDate: Instant? = null) = GeneralArtemisNotification(
        courseNotificationDTO = dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
            .copy(flatParameters = parameters.copy(courseIconUrl = "courses/3/icons/icon.png", dueDate = dueDate?.toString())),
        version = SUPPORTED_VERSION
    )

    @Test
    fun `a general notification without course icon shows the app icon`() = runTest {
        notificationManager().cancelAll()
        var requested = false
        val manager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> requested = true; null })

        manager.popGeneralNotification(token, notification(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION))

        assertEquals(false, requested)
        val child = notificationManager().activeNotifications
            .single { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.notification
        assertNotNull(child.getLargeIcon())
    }

    @Test
    fun `no lock screen version names what the notification is about or mentions plagiarism`() = runTest {
        val hidden = listOf(EXERCISE_TITLE, LECTURE_TITLE, GROUP_TITLE, "Introduction", "Lorem", "plagiarism", "similarity", "verdict", "%")
        GeneralNotificationType.entries.forEach { type ->
            val title = publicTitleOf(type)
            hidden.forEach { text -> assertFalse(title.contains(text, ignoreCase = true), "$type shows '$title'") }
        }

        assertEquals("Artemis", publicTitleOf(GeneralNotificationType.NEW_PLAGIARISM_CASE_NOTIFICATION))
        assertEquals("Quiz Started", publicTitleOf(GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION))
        assertEquals("Iris", publicTitleOf(GeneralNotificationType.IRIS_RESPONSE_NOTIFICATION))
    }

    private suspend fun publicTitleOf(type: GeneralNotificationType): String =
        assertNotNull(show(type).publicVersion).extras.getCharSequence(Notification.EXTRA_TITLE).toString()

    /**
     * @return the notification that is shown for a push of the type, without the summary of its course.
     */
    private suspend fun show(type: GeneralNotificationType): Notification {
        notificationManager().cancelAll()
        generalNotificationManager.popGeneralNotification(token, notification(type))
        return notificationManager().activeNotifications
            .single { it.notification.flags and Notification.FLAG_GROUP_SUMMARY == 0 }.notification
    }

    @Test
    fun `a general notification without course title stands on its own`() = runTest {
        notificationManager().cancelAll()

        generalNotificationManager.popGeneralNotification(
            token,
            GeneralArtemisNotification(
                courseNotificationDTO = dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)
                    .copy(flatParameters = parameters.copy(courseTitle = null)),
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
            token,
            markAsRead.getLongExtra("course_id", 0),
            markAsRead.getIntExtra("notification_id", 0),
            ActiveNotificationsProvider.system(context)
        )
        assertEquals(0, notificationManager().activeNotifications.size)
    }
}
