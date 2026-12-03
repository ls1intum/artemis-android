package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.target.CommunicationPostTarget
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ChannelManagementNotificationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } returns null
    }

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = mockk<ArtemisImageProvider>(relaxed = true),
        accountDataService = accountDataService
    )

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

        assertEquals(listOf(-111L, -112L, -113L), listOf(added, removed, deleted))
        listOf(-111L, -112L, -113L).forEach { key ->
            assertEquals("pushtest-loeschen", dao.getCommunication(key).containerTitle)
        }
        assertEquals(-1L, dao.getCommunication(-111).target.postId)
        assertEquals(0L, dao.getCommunication(-112).target.postId)
    }

    @Test
    fun `the same event delivered twice is stored once`() = runTest {
        val notification = notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = 101)

        assertEquals(-111L, dao.insert(notification))
        assertNull(dao.insert(notification))
        assertEquals(1, dao.getCommunicationMessages(-111).size)
    }

    @Test
    fun `events without usable notification id are skipped`() = runTest {
        assertNull(dao.insert(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = 0)))
        assertNull(dao.insert(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = Long.MAX_VALUE)))
    }

    @Test
    fun `legacy shared groups are removed once and new notifications have no actions`() = runTest {
        insertLegacyGroup(-1)
        insertLegacyGroup(0)

        manager.popNotification(notification(StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION, notificationId = 103))

        assertNull(dao.findCommunication(-1))
        assertNull(dao.findCommunication(0))
        val stored = assertNotNull(dao.findCommunication(-113))

        val posted = context.getSystemService(NotificationManager::class.java).activeNotifications
            .single { it.id == stored.notificationId }
            .notification
        assertTrue(posted.actions.isNullOrEmpty())
        val text = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(posted)?.messages?.single()?.text
        assertEquals("pushtest-loeschen was deleted.", text.toString())

        // A group stored under a legacy key after the cleanup is not removed again.
        insertLegacyGroup(-1)
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, notificationId = 104))
        assertNotNull(dao.findCommunication(-1))
    }

    private suspend fun PushCommunicationDao.insert(notification: CommunicationArtemisNotification): Long? =
        insertNotification(
            artemisNotification = notification,
            generateNotificationId = { 1 },
            isPostFromAppUser = { false }
        )

    private suspend fun insertLegacyGroup(key: Long) {
        dao.insertPushCommunication(
            PushCommunicationEntity(
                parentId = key,
                notificationId = 500 + key.toInt(),
                notificationTypeString = StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION.name,
                courseTitle = "Test Course",
                containerTitle = "Group Chat",
                targetString = "{}",
                conversationTypeString = null
            )
        )
    }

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
            parameters = CourseNotificationParameters(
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
