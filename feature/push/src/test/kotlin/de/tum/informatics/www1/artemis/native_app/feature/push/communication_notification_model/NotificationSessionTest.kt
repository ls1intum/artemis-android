package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.GeneralNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteCourseNotificationsReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.GeneralNotificationDismissReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * Notifications belong to the session they were received for: they are only stored and shown while it is current, and
 * their intents act only for it.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NotificationSessionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    /**
     * Like the push cleanup of the app: an ended session leaves no communications and no notifications.
     */
    private val pushCleanup = object : SessionEndCleanup {
        override val id: String = "push"
        override val order: Int = 10

        override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) = hardPurge()

        override suspend fun hardPurge() {
            dao.deleteAll()
            notificationManager().cancelAll()
        }
    }

    private val sessions = TestSessionGate(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        cleanups = listOf(pushCleanup)
    )

    private val tokenA: SessionToken = runBlocking { sessions.login("alice") }.token

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } returns null
    }

    private val artemisImageProvider: ArtemisImageProvider = mockk {
        coEvery { loadArtemisImage(any(), any()) } returns mockk<ErrorResult>(relaxed = true)
    }

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService,
        sessionGate = sessions.gate,
        shortcutPublisher = mockk(relaxed = true),
        notificationImages = NotificationImages { _, _ -> null },
        imageFiles = mockk(relaxed = true),
        pdfPreviews = mockk(relaxed = true)
    )

    /**
     * The summaries remember recent posts and cancels for a few seconds, not across tests.
     */
    @Before
    fun forgetRecentGroupChanges() = CommunicationNotificationSummary.forgetAll()

    @After
    fun tearDown() {
        stopKoin()
        databaseProvider.database.close()
    }

    @Test
    fun `a push decrypted for session A is not stored or shown once B began`() = runBlocking {
        // The push was received and decrypted for A, then A ends and B begins before it is stored.
        sessions.logout()
        sessions.login("bob")

        manager.popNotification(tokenA, notification(postId = 51))

        assertEquals(emptyList(), dao.getCommunications())
        assertEquals(emptyList(), notificationManager().activeNotifications.toList())
    }

    @Test
    fun `a push of session A whose notification is still being prepared is not shown once A ended`() = runBlocking {
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        coEvery { artemisImageProvider.loadArtemisImage(any(), "/images/slow.png") } coAnswers {
            loading.complete(Unit)
            release.await()
            mockk<ErrorResult>(relaxed = true)
        }

        val pop = async(Dispatchers.IO) { manager.popNotification(tokenA, notification(postId = 51, authorImageUrl = "/images/slow.png")) }
        withTimeout(5_000) { loading.await() }

        // The preparation runs outside of the gate, so the session can end meanwhile.
        withTimeout(5_000) { sessions.logout() }
        sessions.login("bob")
        release.complete(Unit)
        withTimeout(5_000) { pop.await() }

        assertEquals(emptyList(), dao.getCommunications())
        assertEquals(emptyList(), notificationManager().activeNotifications.toList())
    }

    @Test
    fun `a general notification is only shown for the current session and names it`() = runBlocking {
        val generalNotificationManager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> null })
        generalNotificationManager.popGeneralNotification(tokenA, generalNotification())
        // The notification and the summary of its course.
        val shown = notificationManager().activeNotifications
        assertEquals(2, shown.size)
        shown.forEach { assertEquals(tokenA, NotificationSession.read(shadowOf(it.notification.contentIntent).savedIntent)) }
        notificationManager().cancelAll()

        sessions.logout()
        generalNotificationManager.popGeneralNotification(tokenA, generalNotification())

        assertEquals(emptyList(), notificationManager().activeNotifications.toList())
    }

    @Test
    fun `the content intents of two sessions never alias and carry their session`() = runBlocking {
        manager.popNotification(tokenA, notification(postId = 51))
        val intentA = contentIntentOfOnlyNotification()
        sessions.logout()
        val tokenB = sessions.login("bob").token
        manager.popNotification(tokenB, notification(postId = 51))
        val intentB = contentIntentOfOnlyNotification()

        assertNotEquals(tokenA.generation, tokenB.generation)
        assertNotEquals(intentA, intentB)
        assertEquals(tokenA, NotificationSession.read(shadowOf(intentA).savedIntent))
        assertEquals(tokenB, NotificationSession.read(shadowOf(intentB).savedIntent))
    }

    @Test
    fun `a reused content intent of an ended session only cancels its notification and does not navigate`() = runBlocking {
        manager.popNotification(tokenA, notification(postId = 51))
        val staleIntent = Intent(shadowOf(contentIntentOfOnlyNotification()).savedIntent)
        val notificationIdA = dao.getCommunications().single().notificationId
        sessions.logout()
        sessions.login("bob")
        val tappedManager: CommunicationNotificationManager = mockk(relaxed = true)
        // The stale notification is still shown, e.g. because cancelling it failed.
        notificationManager().notify(notificationIdA, android.app.Notification())

        val isCurrent = CommunicationNotificationTap.handle(context, staleIntent, sessions.gate, tappedManager)

        assertFalse(isCurrent)
        assertNull(staleIntent.data)
        verify(exactly = 0) { tappedManager.onNotificationTapped(any(), any()) }
        assertTrue(notificationManager().activeNotifications.none { it.id == notificationIdA })
    }

    @Test
    fun `a content intent of the current session is handled and keeps its link`() = runBlocking {
        manager.popNotification(tokenA, notification(postId = 51))
        val intent = Intent(shadowOf(contentIntentOfOnlyNotification()).savedIntent)
        val link = intent.data
        val tappedManager: CommunicationNotificationManager = mockk(relaxed = true)

        val isCurrent = CommunicationNotificationTap.handle(context, intent, sessions.gate, tappedManager)

        assertTrue(isCurrent)
        assertTrue(link != null)
        assertEquals(link, intent.data)
        verify(exactly = 1) { tappedManager.onNotificationTapped(tokenA, any()) }
    }

    @Test
    fun `an action of a general notification of an ended session only cancels its notification`() = runBlocking {
        val generalNotificationManager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> null })
        generalNotificationManager.popGeneralNotification(tokenA, generalNotification())
        val general = notificationManager().activeNotifications.single { it.tag == null }
        val openCourse = Intent(shadowOf(general.notification.actions.first().actionIntent).savedIntent)
        val forged = Intent(openCourse).putExtra("push_communication_tap_general_token", "forged")
        val tappedManager: CommunicationNotificationManager = mockk(relaxed = true)
        sessions.logout()
        sessions.login("bob")

        // The stale notification is still shown, e.g. because cancelling it failed.
        notificationManager().notify(general.id, android.app.Notification())
        assertFalse(CommunicationNotificationTap.handle(context, forged, sessions.gate, tappedManager))
        assertTrue(notificationManager().activeNotifications.any { it.id == general.id })

        assertFalse(CommunicationNotificationTap.handle(context, openCourse, sessions.gate, tappedManager))
        assertNull(openCourse.data)
        assertTrue(notificationManager().activeNotifications.none { it.id == general.id })
        verify(exactly = 0) { tappedManager.onNotificationTapped(any(), any()) }
    }

    @Test
    fun `marking a general notification as read removes it only in its own session`() = runBlocking {
        startKoin { modules(module { single<SessionGate> { sessions.gate } }) }
        val action = "test_dismiss_general_action"
        context.registerReceiver(GeneralNotificationDismissReceiver(), IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        val generalNotificationManager = GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> null })
        generalNotificationManager.popGeneralNotification(tokenA, generalNotification())
        val general = notificationManager().activeNotifications.single { it.tag == null }
        val markAsRead = Intent(shadowOf(general.notification.actions.last().actionIntent).savedIntent)
        val otherSession = NotificationSession.put(Intent(markAsRead), tokenA.copy(generation = tokenA.generation + 1))

        context.sendBroadcast(otherSession.setComponent(null).setAction(action))
        shadowOf(Looper.getMainLooper()).idle()
        delay(500)
        assertEquals(2, notificationManager().activeNotifications.size)

        context.sendBroadcast(markAsRead.setComponent(null).setAction(action))
        shadowOf(Looper.getMainLooper()).idle()
        // It was the last one of its course, so the summary goes with it.
        withTimeout(5_000) { while (notificationManager().activeNotifications.isNotEmpty()) delay(10) }
    }

    @Test
    fun `an ordinary link is not treated as a notification`() {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://artemis.example/courses/3"))
        val tappedManager: CommunicationNotificationManager = mockk(relaxed = true)

        assertTrue(CommunicationNotificationTap.handle(context, intent, sessions.gate, tappedManager))
        assertEquals("https://artemis.example/courses/3", intent.dataString)
    }

    @Test
    fun `dismissing the summary waits until the session of a new process is restored`() = runBlocking {
        val recovery = CompletableDeferred<Unit>()
        val restarted = sessions.restart(CoroutineScope(SupervisorJob() + Dispatchers.Default), recovery)
        val deleted = CompletableDeferred<Unit>()
        val summaryManager: CommunicationNotificationManager = mockk(relaxed = true) {
            coEvery { deleteCourseCommunications(3) } answers { deleted.complete(Unit) }
        }
        startKoin {
            modules(
                module {
                    single { summaryManager }
                    single<SessionGate> { restarted.gate }
                }
            )
        }
        val action = "test_delete_course_restart_action"
        context.registerReceiver(DeleteCourseNotificationsReceiver(), IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)

        context.sendBroadcast(deleteIntentOfSummary(tokenA, courseId = 3).setComponent(null).setAction(action))
        shadowOf(Looper.getMainLooper()).idle()
        delay(200)
        assertFalse(deleted.isCompleted)

        recovery.complete(Unit)
        withTimeout(5_000) { deleted.await() }
    }

    @Test
    fun `dismissing the summary of an ended session does not delete the communications of the current one`() = runBlocking {
        val summaryManager: CommunicationNotificationManager = mockk(relaxed = true)
        startKoin {
            modules(
                module {
                    single { summaryManager }
                    single<SessionGate> { sessions.gate }
                }
            )
        }
        val staleDeleteIntent = deleteIntentOfSummary(tokenA, courseId = 3)
        sessions.logout()
        val tokenB = sessions.login("bob").token
        val currentDeleteIntent = deleteIntentOfSummary(tokenB, courseId = 3)
        // The delete intents, delivered to the receiver.
        val action = "test_delete_course_session_action"
        context.registerReceiver(DeleteCourseNotificationsReceiver(), IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)

        context.sendBroadcast(staleDeleteIntent.setComponent(null).setAction(action))
        shadowOf(Looper.getMainLooper()).idle()
        delay(500)
        coVerify(exactly = 0) { summaryManager.deleteCourseCommunications(any()) }

        context.sendBroadcast(currentDeleteIntent.setComponent(null).setAction(action))
        shadowOf(Looper.getMainLooper()).idle()
        withTimeout(5_000) {
            while (true) {
                try {
                    coVerify(exactly = 1) { summaryManager.deleteCourseCommunications(3) }
                    break
                } catch (_: AssertionError) {
                    delay(10)
                }
            }
        }
    }

    private fun deleteIntentOfSummary(token: SessionToken, courseId: Long): Intent {
        val pendingIntent: PendingIntent = DeleteCourseNotificationsReceiver.buildPendingIntent(context, token, courseId)
        return Intent(shadowOf(pendingIntent).savedIntent)
    }

    private fun notificationManager() = context.getSystemService(NotificationManager::class.java)

    private fun contentIntentOfOnlyNotification(): PendingIntent =
        notificationManager().activeNotifications.single { it.tag == null }.notification.contentIntent

    private fun notification(postId: Long, authorImageUrl: String? = null) = CommunicationArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            notificationId = postId,
            courseId = 3,
            creationDate = Clock.System.now(),
            category = NotificationCategory.COMMUNICATION,
            flatParameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                postMarkdownContent = "text",
                channelName = "random",
                channelType = "channel",
                postId = postId,
                authorId = 6L,
                authorName = "Other Person",
                authorImageUrl = authorImageUrl,
                channelId = 11
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )

    private fun generalNotification() = GeneralArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = GeneralNotificationType.NEW_EXERCISE_NOTIFICATION,
            notificationId = 1L,
            courseId = 1L,
            creationDate = Clock.System.now(),
            category = NotificationCategory.GENERAL,
            flatParameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                exerciseId = 4L,
                exerciseTitle = "Exercise"
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )
}
