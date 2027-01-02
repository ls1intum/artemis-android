package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CommunicationPostTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.every
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ChannelManagementNotificationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } returns null
    }

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /**
     * The session the notifications are received for.
     */
    private val token: SessionToken = runBlocking { sessions.login() }.token

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = mockk<ArtemisImageProvider>(relaxed = true),
        accountDataService = accountDataService,
        sessionGate = sessions.gate,
        shortcutPublisher = mockk(relaxed = true) {
            every { push(any()) } returns true
            every { find(any()) } returns null
        },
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
        databaseProvider.database.close()
    }

    @Test
    fun `removed and deleted notifications open the course communication`() {
        val removedOrDeleted = target(postId = 0, conversationId = 0)
        assertEquals("artemis://courses/3/communication", NotificationTargetManager.getMetisDeeplink(removedOrDeleted))
        assertNull(NotificationTargetManager.getMetisDeeplink(removedOrDeleted.copy(courseId = 0)))
    }

    @Test
    fun `other notifications keep their targets`() {
        assertEquals(
            "artemis://courses/3/communication?conversationId=463",
            NotificationTargetManager.getMetisDeeplink(target(postId = -1, conversationId = 463))
        )
        assertEquals(
            "artemis://courses/3/463/51",
            NotificationTargetManager.getMetisDeeplink(target(postId = 51, conversationId = 463))
        )
    }

    @Test
    fun `each event of the same channel is its own notification with the channel name`() = runTest {
        val added = dao.insert(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = 101))
        val removed = dao.insert(notification(StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION, notificationId = 102))
        val deleted = dao.insert(notification(StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION, notificationId = 103))

        assertEquals(listOf(-111L, -112L, -113L).map(::managementKey), listOf(added, removed, deleted))
        listOf(-111L, -112L, -113L).forEach { key ->
            assertEquals("pushtest-loeschen", dao.getCommunication(PushCommunicationKind.CHANNEL_MANAGEMENT, key).containerTitle)
        }
        assertEquals(-1L, dao.getCommunication(PushCommunicationKind.CHANNEL_MANAGEMENT, -111).target.postId)
        assertEquals(0L, dao.getCommunication(PushCommunicationKind.CHANNEL_MANAGEMENT, -112).target.postId)
    }

    @Test
    fun `the same event delivered twice is stored once`() = runTest {
        val notification = notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = 101)

        assertEquals(managementKey(-111L), dao.insert(notification))
        assertNull(dao.insert(notification))
        assertEquals(1, dao.getCommunicationMessages(PushCommunicationKind.CHANNEL_MANAGEMENT, -111).size)
    }

    @Test
    fun `events without usable notification id are skipped`() = runTest {
        assertNull(dao.insert(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = 0)))
        assertNull(dao.insert(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = Long.MAX_VALUE)))
    }

    @Test
    fun `channel management notifications have no actions and show the event text`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION, notificationId = 103))

        val stored = assertNotNull(dao.findCommunication(PushCommunicationKind.CHANNEL_MANAGEMENT, -113))

        val posted = context.getSystemService(NotificationManager::class.java).activeNotifications
            .single { it.id == stored.notificationId }
            .notification
        assertTrue(posted.actions.isNullOrEmpty())
        // A hint about a conversation is a normal notification with a long text, titled with the conversation.
        assertNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(posted))
        assertEquals("pushtest-loeschen was deleted.", posted.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        assertEquals("pushtest-loeschen was deleted.", posted.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    private fun managementKey(id: Long) = PushCommunicationKey(PushCommunicationKind.CHANNEL_MANAGEMENT, id)

    private suspend fun PushCommunicationDao.insert(notification: CommunicationArtemisNotification): PushCommunicationKey? =
        insertNotification(
            artemisNotification = notification,
            generateNotificationId = { 1 },
            isPostFromAppUser = { false }
        )

    private fun target(postId: Long, conversationId: Long) = CommunicationPostTarget(
        message = CommunicationPostTarget.MESSAGE_NEW_MESSAGE,
        entity = "message",
        postId = postId,
        courseId = 3,
        conversationId = conversationId
    )

    private fun notification(
        type: StandalonePostCommunicationNotificationType,
        notificationId: Long
    ) = CommunicationArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = type,
            notificationId = notificationId,
            courseId = 3L,
            creationDate = Clock.System.now(),
            category = NotificationCategory.COMMUNICATION,
            flatParameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                channelName = "pushtest-loeschen",
                channelId = 463L,
                channelModerator = "Markus Paulsen",
                deletingUser = "Markus Paulsen",
                authorId = 5L
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )
}
