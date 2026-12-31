package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationChannel
import android.app.PendingIntent
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Looper
import android.os.SystemClock
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPriorityClass
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.sortKey
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.GeneralNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteCourseNotificationsReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.GeneralNotificationDismissReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.GeneralNotificationTapToken
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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
import org.robolectric.shadows.ShadowSystemClock
import java.util.concurrent.TimeUnit
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The notifications of a course form one group with a summary that opens the communication of the course.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NotificationGroupSummaryTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } returns null
    }

    private val managerJob = Job()

    /**
     * While closed, the next lookup of a communication waits, and with it the manager operation that holds the mutex.
     */
    private var lookupGate: CompletableDeferred<Unit>? = null

    private val gatedDao = object : PushCommunicationDao by dao {
        override suspend fun findCommunication(kind: PushCommunicationKind, parentId: Long): PushCommunicationEntity? {
            lookupGate?.let { gate ->
                lookupGate = null
                gate.await()
            }
            return dao.findCommunication(kind, parentId)
        }
    }

    private val gatedDatabaseProvider = object : PushCommunicationDatabaseProvider {
        override val database = databaseProvider.database
        override val pushCommunicationDao: PushCommunicationDao = gatedDao
    }

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /**
     * The session the notifications are received for.
     */
    private val token: SessionToken = runBlocking { sessions.login() }.token

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = gatedDatabaseProvider,
        artemisImageProvider = mockk(relaxed = true),
        accountDataService = accountDataService,
        sessionGate = sessions.gate,
        shortcutPublisher = mockk(relaxed = true) {
            every { push(any()) } returns true
            every { find(any()) } returns null
        },
        notificationImages = NotificationImages { _, _ -> null },
        imageFiles = mockk(relaxed = true),
        pdfPreviews = mockk(relaxed = true),
        scope = CoroutineScope(managerJob + Dispatchers.IO)
    )

    /**
     * The summaries remember recent posts and cancels for a few seconds, not across tests.
     */
    @Before
    fun forgetRecentGroupChanges() = CommunicationNotificationSummary.forgetAll()

    @After
    fun tearDown() {
        stopKoin()
        managerJob.cancel()
        databaseProvider.database.close()
    }

    @Test
    fun `notifications of a course are grouped under a summary that opens the course communication`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))

        val children = children()
        assertEquals(2, children.size)
        children.forEach { child -> assertEquals("communication_course_3", child.notification.group) }

        val summary = summary(3).notification
        assertEquals("communication_course_3", summary.group)
        assertTrue(summary.flags and Notification.FLAG_GROUP_SUMMARY != 0)
        assertTrue(summary.flags and Notification.FLAG_AUTO_CANCEL != 0)
        assertEquals(Notification.GROUP_ALERT_CHILDREN, summary.groupAlertBehavior)
        assertEquals("Test Course", summary.extras.getString(Notification.EXTRA_TITLE))
        // The header of the group names the course.
        assertEquals("Test Course", summary.extras.getString(Notification.EXTRA_SUB_TEXT))

        val contentIntent = shadowOf(summary.contentIntent).savedIntent
        assertEquals("artemis://courses/3/communication", contentIntent.dataString)
        assertEquals(CommunicationNotificationTap.Tap.Course(3), CommunicationNotificationTap.consume(Intent(contentIntent)))
        assertEquals(
            DeleteCourseNotificationsReceiver::class.java.name,
            shadowOf(summary.deleteIntent).savedIntent.component?.className
        )
    }

    @Test
    fun `every conversation is in the group of its course, ordered by priority`() = runTest {
        manager.popNotification(
            token,
            notification(courseId = 3, channelId = 11, postId = 51, type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION)
        )
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))

        val children = children()
        assertEquals(2, children.size)
        children.forEach { child -> assertEquals("communication_course_3", child.notification.group) }
        // The announcement comes first, the chat after it.
        assertEquals(
            listOf(NotificationPriorityClass.ANNOUNCEMENT.sortKey, NotificationPriorityClass.CHAT.sortKey),
            children.sortedBy { it.notification.sortKey }.map { it.notification.sortKey }
        )
        assertNotNull(summary(3))
    }

    @Test
    fun `a general notification keeps the summary when the last conversation of its course is removed`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        popGeneralNotification(courseId = 3)

        manager.deleteCommunication(PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11))

        assertNotNull(summary(3))
        assertEquals(listOf("communication_course_3"), children().map { it.notification.group })
    }

    @Test
    fun `each course has its own summary`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 4, channelId = 21, postId = 61))

        assertNotNull(summary(3))
        assertNotNull(summary(4))
        assertEquals(setOf("communication_course_3", "communication_course_4"), children().map { it.notification.group }.toSet())
    }

    @Test
    fun `the summary is removed with the last notification of its course only`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))

        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)
        assertNotNull(summary(3))

        manager.deleteCommunication(PushCommunicationKey(PushCommunicationKind.CONVERSATION, 12))
        assertNull(findSummary(3))
        assertEquals(emptyList(), children())
    }

    @Test
    fun `dismissing the summary clears all notifications of its course`() = runBlocking {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))
        manager.popNotification(token, notification(courseId = 4, channelId = 21, postId = 61))
        startKoin {
            modules(
                module {
                    single<CommunicationNotificationManager> { manager }
                    single<SessionGate> { sessions.gate }
                }
            )
        }

        // The delete intent of the summary, delivered to its receiver.
        val action = "test_delete_course_action"
        context.registerReceiver(DeleteCourseNotificationsReceiver(), IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        val deleteIntent = shadowOf(summary(3).notification.deleteIntent).savedIntent
        removeCourseFromTray(3)
        context.sendBroadcast(Intent(deleteIntent).setComponent(null).setAction(action))
        shadowOf(Looper.getMainLooper()).idle()
        // Cancelling the summary is the last step of the receiver's work.
        withTimeout(5_000) {
            while (findSummary(3) != null || dao.getCommunications().any { it.target.courseId == 3L }) delay(10)
        }

        assertNull(findSummary(3))
        assertNotNull(summary(4))
        assertEquals(listOf(4L), dao.getCommunications().map { it.target.courseId })
        assertEquals(listOf("communication_course_4"), children().map { it.notification.group })
    }

    @Test
    fun `stored communications without a shown notification do not keep a summary`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        // A reboot clears the tray without delete intents, the stored communication stays. It also ends the process.
        notificationManager().cancelAll()
        CommunicationNotificationSummary.forgetAll()
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))
        assertEquals(2, dao.getCommunications().size)
        assertEquals(1, children().size)
        assertNotNull(summary(3))

        manager.deleteCommunication(PushCommunicationKey(PushCommunicationKind.CONVERSATION, 12))

        assertEquals(emptyList(), children())
        assertNull(findSummary(3))
    }

    @Test
    fun `cleaning up a course keeps a summary while another of its notifications is shown`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))
        val stale = dao.getCommunication(PushCommunicationKind.CONVERSATION, 11)
        notificationManager().cancel(stale.notificationId)

        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)

        assertNotNull(summary(3))
        assertEquals(1, children().size)
    }

    @Test
    fun `a message arriving between the tap and the cleanup keeps its notification`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))
        manager.popNotification(token, notification(courseId = 4, channelId = 21, postId = 61))

        // The summary of the course is tapped, the system removes it and its notifications.
        removeCourseFromTray(3)
        // A message of an already known and a new conversation arrives before the cleanup runs.
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 53))
        manager.popNotification(token, notification(courseId = 3, channelId = 13, postId = 54))

        manager.deleteCourseCommunications(3)

        assertEquals(
            setOf(11L, 13L),
            dao.getCommunications().filter { it.target.courseId == 3L }.map { it.target.conversationId }.toSet()
        )
        assertEquals(2, children().count { it.notification.group == "communication_course_3" })
        assertNotNull(summary(3))
        assertEquals(1, children().count { it.notification.group == "communication_course_4" })
        assertNotNull(summary(4))
    }

    @Test
    fun `cleaning up a course removes stale communications and its summary`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        notificationManager().cancelAll()

        manager.deleteCourseCommunications(3)

        assertEquals(emptyList(), dao.getCommunications())
        assertNull(findSummary(3))
    }

    @Test
    fun `content intents name the tapped notification and are distinct for notifications opening the same link`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(
            token,
            notification(
                courseId = 3,
                channelId = 11,
                postId = null,
                type = StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION,
                notificationId = 90
            )
        )
        val conversation = dao.getCommunication(PushCommunicationKind.CONVERSATION, 11)
        val added = dao.getCommunication(PushCommunicationKind.CHANNEL_MANAGEMENT, -100)

        val conversationIntent = contentIntent(conversation)
        val addedIntent = contentIntent(added)
        assertEquals(conversationIntent.dataString, addedIntent.dataString)
        assertFalse(conversationIntent.filterEquals(addedIntent))
        assertEquals(
            CommunicationNotificationTap.Tap.Communication(conversation.key, conversation.notificationId),
            CommunicationNotificationTap.consume(Intent(conversationIntent))
        )
    }

    @Test
    fun `a tapped notification is removed even when its caller is gone`() = runBlocking {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))
        val tapped = dao.getCommunication(PushCommunicationKind.CONVERSATION, 11)

        // Another operation holds the mutex while the tap is reported.
        val gate = CompletableDeferred<Unit>()
        lookupGate = gate
        val busy = launch(Dispatchers.IO) {
            manager.deleteCommunication(PushCommunicationKey(PushCommunicationKind.THREAD, 99))
        }
        withTimeout(5_000) {
            while (lookupGate != null) delay(10)
        }

        // The activity that reports the tap is destroyed while the cleanup waits for the mutex.
        val activityScope = CoroutineScope(Job())
        activityScope.launch(start = CoroutineStart.UNDISPATCHED) {
            manager.onNotificationTapped(token, CommunicationNotificationTap.Tap.Communication(tapped.key, tapped.notificationId))
        }
        activityScope.cancel()
        assertNotNull(dao.findCommunication(tapped.kind, tapped.parentId))

        gate.complete(Unit)
        busy.join()
        withTimeout(5_000) { managerJob.children.toList().joinAll() }

        assertNull(dao.findCommunication(tapped.kind, tapped.parentId))
        assertNotNull(dao.findCommunication(PushCommunicationKind.CONVERSATION, 12))
        assertNotNull(summary(3))

        // Tapping the summary makes the system remove it and all notifications of its course.
        removeCourseFromTray(3)
        manager.onNotificationTapped(token, CommunicationNotificationTap.Tap.Course(3))
        withTimeout(5_000) { managerJob.children.toList().joinAll() }
        assertEquals(emptyList(), dao.getCommunications())
        assertNull(findSummary(3))
    }

    @Test
    fun `tap extras are read once and ignored when the app is relaunched from the recent apps`() {
        val key = PushCommunicationKey(PushCommunicationKind.THREAD, 51)
        val intent = Intent()
        CommunicationNotificationTap.putCommunication(intent, token, key, 7)

        assertEquals(CommunicationNotificationTap.Tap.Communication(key, 7), CommunicationNotificationTap.consume(intent))
        assertNull(CommunicationNotificationTap.consume(intent))
        assertNull(CommunicationNotificationTap.consume(Intent()))
        assertNull(CommunicationNotificationTap.consume(null))

        val fromHistory = Intent().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
        CommunicationNotificationTap.putCourse(fromHistory, token, 3)
        assertNull(CommunicationNotificationTap.consume(fromHistory))
    }

    @Test
    fun `the summary lists the newest notifications of its course and tells how many on the lock screen`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        ShadowSystemClock.advanceBy(1, TimeUnit.SECONDS)
        popGeneralNotification(courseId = 3)

        val summary = summary(3).notification
        val lines = assertNotNull(summary.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)).map { it.toString() }
        // The newest first, the general notification was posted after the conversation.
        assertEquals(2, lines.size)
        assertTrue(lines[0].startsWith("Exercise"), lines[0])
        // An announcement is named like in its notification.
        assertEquals("Announcement: Other Person: text", lines[1])
        assertEquals("2 new notifications", summary.extras.getCharSequence(Notification.EXTRA_TEXT).toString())

        val public = assertNotNull(summary.publicVersion)
        assertEquals("Artemis", public.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals("2 new notifications", public.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertNull(public.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES))
    }

    @Test
    fun `the summary names the sender of a direct message once`() = runTest {
        val post = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION
        manager.popNotification(
            token,
            notification(courseId = 3, channelId = 11, postId = 51, type = post, channelType = "oneToOneChat", channelName = "Other Person")
        )
        ShadowSystemClock.advanceBy(1, TimeUnit.SECONDS)
        manager.popNotification(
            token,
            notification(courseId = 3, channelId = 11, postId = 51, type = ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17)
        )
        // A channel names its sender, also if it is called like the sender.
        ShadowSystemClock.advanceBy(1, TimeUnit.SECONDS)
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52, type = post, channelName = "Other Person"))

        val lines = assertNotNull(summary(3).notification.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES))
        assertEquals(
            setOf("Other Person: text", "Re: Other Person: text", "Other Person: Other Person: text"),
            lines.map { it.toString() }.toSet()
        )
    }

    @Test
    fun `the summary lists at most five notifications but counts all of them`() = runTest {
        (1L..6L).forEach { index ->
            manager.popNotification(token, notification(courseId = 3, channelId = 10 + index, postId = 50 + index))
        }

        val summary = summary(3).notification
        assertEquals(5, assertNotNull(summary.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)).size)
        assertEquals("6 new notifications", summary.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun `removing a conversation updates the list and the count of the summary`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        manager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))

        manager.deleteCommunication(PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11))

        val summary = summary(3).notification
        assertEquals(1, assertNotNull(summary.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)).size)
        assertEquals("1 new notification", summary.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals("Test Course", summary.extras.getCharSequence(Notification.EXTRA_SUB_TEXT).toString())
    }

    @Test
    fun `a general notification opens its course, can be marked as read and reports when it is dismissed`() = runTest {
        popGeneralNotification(courseId = 3)
        val general = generalChild()

        val actions = general.notification.actions.toList()
        assertEquals(listOf("Open course", "Mark as read"), actions.map { it.title.toString() })

        val openCourse = shadowOf(actions[0].actionIntent).savedIntent
        assertEquals("artemis://courses/3", openCourse.dataString)
        assertEquals(
            CommunicationNotificationTap.Tap.General(3, general.id, GeneralNotificationTapToken.of(context, 3, general.id)),
            CommunicationNotificationTap.consume(Intent(openCourse))
        )

        val markAsRead = actions[1]
        assertEquals(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ, markAsRead.semanticAction)
        val markAsReadIntent = shadowOf(markAsRead.actionIntent)
        assertTrue(markAsReadIntent.isBroadcastIntent)
        assertEquals(GeneralNotificationDismissReceiver::class.java.name, markAsReadIntent.savedIntent.component?.className)

        val deleteIntent = shadowOf(general.notification.deleteIntent)
        assertEquals(GeneralNotificationDismissReceiver::class.java.name, deleteIntent.savedIntent.component?.className)
        // The action and the delete intent are distinct intents, the tap and the action that opens the course too.
        assertNotEquals(markAsRead.actionIntent, general.notification.deleteIntent)
        assertNotEquals(actions[0].actionIntent, general.notification.contentIntent)
    }

    @Test
    fun `a general notification that opens its course has no action for it`() = runTest {
        popGeneralNotification(courseId = 3, type = GeneralNotificationType.TUTORIAL_GROUP_ASSIGNED_NOTIFICATION)

        assertEquals(listOf("Mark as read"), generalChild().notification.actions.map { it.title.toString() })
    }

    @Test
    fun `a removed general notification takes the summary with it when it was the last one`() = runTest {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        popGeneralNotification(courseId = 3)
        val general = generalChild()

        CommunicationNotificationSummary.removeChild(context, token, 3, general.id, ActiveNotificationsProvider.system(context))
        assertEquals(1, children().size)
        assertEquals("1 new notification", summary(3).notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())

        manager.deleteCommunication(PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11))
        popGeneralNotification(courseId = 3)
        CommunicationNotificationSummary.removeChild(context, token, 3, generalChild().id, ActiveNotificationsProvider.system(context))
        assertEquals(emptyList(), activeNotifications())
    }

    @Test
    fun `tapping a general notification removes it from the group`() = runBlocking {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        popGeneralNotification(courseId = 3)
        val general = generalChild()

        // The tap as the notification reports it.
        val tap = assertNotNull(CommunicationNotificationTap.consume(Intent(shadowOf(general.notification.contentIntent).savedIntent)))
        manager.onNotificationTapped(token, tap)
        withTimeout(5_000) { managerJob.children.toList().joinAll() }

        assertEquals(listOf(dao.getCommunication(PushCommunicationKind.CONVERSATION, 11).notificationId), children().map { it.id })
        assertEquals("1 new notification", summary(3).notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun `a notification posted right before a removal is not taken with the summary`() {
        val provider = ActiveNotificationsProvider.system(context)
        val first = groupChild("first")
        notificationManager().notify(1, first)
        CommunicationNotificationSummary.reconcile(context, token, 3, provider, courseTitle = "Test Course", posted = 1 to first)
        // The system lists the second notification only a moment after it was posted.
        val beforeSecond = activeNotifications()
        val stale = ActiveNotificationsProvider { beforeSecond }

        val second = groupChild("second")
        notificationManager().notify(2, second)
        CommunicationNotificationSummary.reconcile(context, token, 3, stale, courseTitle = "Test Course", posted = 2 to second)
        notificationManager().cancel(1)
        CommunicationNotificationSummary.reconcile(context, token, 3, stale, cancelledIds = setOf(1))

        assertEquals("1 new notification", summary(3).notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(listOf(2), children().map { it.id })
    }

    @Test
    fun `a notification posted after its course was removed is kept by the late cleanup`() {
        val provider = ActiveNotificationsProvider.system(context)
        val first = groupChild("first")
        notificationManager().notify(1, first)
        CommunicationNotificationSummary.reconcile(context, token, 3, provider, courseTitle = "Test Course", posted = 1 to first)

        // The summary is dismissed, which removes the course. The app learns of it before the next post, but cleans up
        // only after it, while the system does not list the next post yet.
        removeCourseFromTray(3)
        val removedAt = SystemClock.elapsedRealtime()
        ShadowSystemClock.advanceBy(100, TimeUnit.MILLISECONDS)
        val stale = ActiveNotificationsProvider { emptyList() }
        val second = groupChild("second")
        notificationManager().notify(2, second)
        CommunicationNotificationSummary.reconcile(context, token, 3, stale, courseTitle = "Test Course", posted = 2 to second)
        CommunicationNotificationSummary.reconcile(context, token, 3, stale, groupRemovedAt = removedAt)

        assertEquals("1 new notification", summary(3).notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        assertEquals(listOf(2), children().map { it.id })
    }

    @Test
    fun `a message posted after its course was removed survives the late cleanup of the course`() = runTest {
        // The system lists a post only a moment later.
        var hiddenIds = emptySet<Int>()
        val staleManager = CommunicationNotificationManagerImpl(
            context = context,
            dbProvider = databaseProvider,
            artemisImageProvider = mockk(relaxed = true),
            accountDataService = accountDataService,
            sessionGate = sessions.gate,
            shortcutPublisher = mockk(relaxed = true) {
                every { push(any()) } returns true
                every { find(any()) } returns null
            },
            notificationImages = NotificationImages { _, _ -> null },
            imageFiles = mockk(relaxed = true),
            pdfPreviews = mockk(relaxed = true),
            activeNotifications = ActiveNotificationsProvider { activeNotifications().filter { it.id !in hiddenIds } },
            scope = CoroutineScope(managerJob + Dispatchers.IO)
        )
        staleManager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        // The summary is dismissed, the app learns of it, then a message arrives before the cleanup runs.
        removeCourseFromTray(3)
        val removedAt = SystemClock.elapsedRealtime()
        ShadowSystemClock.advanceBy(100, TimeUnit.MILLISECONDS)
        staleManager.popNotification(token, notification(courseId = 3, channelId = 12, postId = 52))
        val newer = dao.getCommunication(PushCommunicationKind.CONVERSATION, 12)
        hiddenIds = setOf(newer.notificationId)

        staleManager.deleteCourseCommunications(3, removedAt)

        assertNull(dao.findCommunication(PushCommunicationKind.CONVERSATION, 11))
        assertNotNull(dao.findCommunication(PushCommunicationKind.CONVERSATION, 12))
        assertEquals(listOf(newer.notificationId), children().map { it.id })
        assertNotNull(summary(3))
    }

    @Test
    fun `a tap from another app removes no notification`() = runBlocking {
        manager.popNotification(token, notification(courseId = 3, channelId = 11, postId = 51))
        popGeneralNotification(courseId = 3)
        val conversation = dao.getCommunication(PushCommunicationKind.CONVERSATION, 11)
        val general = generalChild()

        // Another app knows neither the token of a notification nor can it compute one.
        manager.onNotificationTapped(token, CommunicationNotificationTap.Tap.General(3, conversation.notificationId, tapToken = null))
        manager.onNotificationTapped(token, CommunicationNotificationTap.Tap.General(3, general.id, tapToken = "forged"))
        manager.onNotificationTapped(
            token,
            CommunicationNotificationTap.Tap.General(3, general.id, GeneralNotificationTapToken.of(context, 4, general.id))
        )
        withTimeout(5_000) { managerJob.children.toList().joinAll() }

        assertEquals(setOf(conversation.notificationId, general.id), children().map { it.id }.toSet())
        assertEquals("2 new notifications", summary(3).notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun `a notification that the system blocks is neither counted nor gets a summary`() {
        val provider = ActiveNotificationsProvider.system(context)
        // The user turned off one of the channels.
        notificationManager().createNotificationChannel(NotificationChannel("off", "Off", NotificationManager.IMPORTANCE_NONE))
        notificationManager().createNotificationChannel(NotificationChannel("on", "On", NotificationManager.IMPORTANCE_DEFAULT))

        val blocked = groupChild("blocked", channelId = "off")
        CommunicationNotificationSummary.reconcile(context, token, 3, provider, courseTitle = "Test Course", posted = 1 to blocked)
        assertNull(findSummary(3))

        val shown = groupChild("shown", channelId = "on")
        notificationManager().notify(2, shown)
        CommunicationNotificationSummary.reconcile(context, token, 3, provider, courseTitle = "Test Course", posted = 2 to shown)
        CommunicationNotificationSummary.reconcile(context, token, 3, provider, courseTitle = "Test Course", posted = 1 to blocked)
        assertEquals("1 new notification", summary(3).notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun `without permission to notify there is no summary`() {
        shadowOf(notificationManager()).setNotificationsEnabled(false)
        val child = groupChild("text")

        CommunicationNotificationSummary.reconcile(
            context, token, 3, ActiveNotificationsProvider { emptyList() }, courseTitle = "Test Course", posted = 1 to child
        )

        assertNull(findSummary(3))
    }

    @Test
    fun `without a session the summary is only removed`() {
        val provider = ActiveNotificationsProvider.system(context)
        val first = groupChild("first")
        val second = groupChild("second")
        notificationManager().notify(1, first)
        notificationManager().notify(2, second)
        CommunicationNotificationSummary.reconcile(context, token, 3, provider, courseTitle = "Test Course", posted = 1 to first)
        notificationManager().cancel(1)
        CommunicationNotificationSummary.reconcile(context, null, 3, provider, cancelledIds = setOf(1))
        assertEquals("2 new notifications", summary(3).notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString())

        notificationManager().cancel(2)
        CommunicationNotificationSummary.reconcile(context, null, 3, provider, cancelledIds = setOf(2))
        assertNull(findSummary(3))
    }

    private fun groupChild(text: String, channelId: String = ArtemisNotificationChannel.MiscNotificationChannel.id): Notification =
        NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Title")
            .setContentText(text)
            .setGroup("communication_course_3")
            .build()

    private fun generalChild() = children().single { it.notification.channelId == ArtemisNotificationChannel.MiscNotificationChannel.id }

    private fun notificationManager() = context.getSystemService(NotificationManager::class.java)

    private fun activeNotifications(): List<StatusBarNotification> =
        notificationManager().activeNotifications.toList()

    /**
     * The system removes a summary and its notifications together when the summary is tapped or dismissed.
     */
    private fun removeCourseFromTray(courseId: Long) {
        activeNotifications()
            .filter { it.notification.group == "communication_course_$courseId" }
            .forEach { notificationManager().cancel(it.tag, it.id) }
    }

    private suspend fun popGeneralNotification(
        courseId: Long,
        type: GeneralNotificationType = GeneralNotificationType.NEW_EXERCISE_NOTIFICATION
    ) {
        mockkObject(NotificationTargetManager)
        try {
            every { NotificationTargetManager.buildOnClickIntent(any(), any(), any(), any()) } answers {
                PendingIntent.getActivity(context, 0, Intent().apply(arg<Intent.() -> Unit>(3)), PendingIntent.FLAG_IMMUTABLE)
            }
            GeneralNotificationManager(context, sessions.gate, NotificationImages { _, _ -> null }).popGeneralNotification(
                token,
                GeneralArtemisNotification(
                    courseNotificationDTO = CourseNotificationDTO(
                        notificationType = type,
                        notificationId = 900L,
                        courseId = courseId,
                        creationDate = Clock.System.now(),
                        category = NotificationCategory.GENERAL,
                        flatParameters = CourseNotificationParameters(
                            courseTitle = "Test Course",
                            exerciseTitle = "Sorting",
                            exerciseId = 7L
                        ),
                        status = NotificationStatus.UNSEEN
                    ),
                    version = 1
                )
            )
        } finally {
            unmockkObject(NotificationTargetManager)
        }
    }

    private fun children() = activeNotifications().filter { it.tag == null }

    private fun findSummary(courseId: Long) = activeNotifications().singleOrNull { it.tag == "communication_course_summary_$courseId" }

    private fun summary(courseId: Long) = assertNotNull(findSummary(courseId))

    private fun contentIntent(communication: PushCommunicationEntity): Intent =
        shadowOf(children().single { it.id == communication.notificationId }.notification.contentIntent).savedIntent

    private fun notification(
        courseId: Long,
        channelId: Long,
        postId: Long?,
        type: CommunicationNotificationType = StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
        notificationId: Long = postId ?: 1,
        channelType: String = "channel",
        channelName: String = "random",
        replyId: Long? = null
    ) = CommunicationArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = type,
            notificationId = notificationId,
            courseId = courseId,
            creationDate = Clock.System.now(),
            category = NotificationCategory.COMMUNICATION,
            flatParameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                postMarkdownContent = "text",
                channelName = channelName,
                channelType = channelType,
                postId = postId,
                authorId = 6L,
                authorName = "Other Person",
                channelId = channelId,
                channelModerator = "Other Person",
                replyId = replyId,
                replyMarkdownContent = if (replyId != null) "text" else null,
                replyAuthorId = if (replyId != null) 6L else null,
                replyAuthorName = if (replyId != null) "Other Person" else null
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )
}
