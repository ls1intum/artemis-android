package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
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

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LegacyReplyGroupCleanupTest {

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
    fun `legacy reply groups are removed once before the first new notification`() = runTest {
        insertStoredGroup(parentId = 17, type = ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION.name)
        insertStoredGroup(parentId = 40, type = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION.name)

        manager.popNotification(newPostNotification(postId = 51))

        assertNull(dao.findCommunication(17))
        assertEquals(emptyList(), dao.getCommunicationMessages(17))
        assertNotNull(dao.findCommunication(40))
        assertNotNull(dao.findCommunication(51))

        // A reply group created after the cleanup is kept by later notifications.
        insertStoredGroup(parentId = 60, type = ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION.name)
        manager.popNotification(newPostNotification(postId = 52))

        assertNotNull(dao.findCommunication(60))
    }

    private suspend fun insertStoredGroup(parentId: Long, type: String) {
        dao.insertPushCommunication(
            PushCommunicationEntity(
                parentId = parentId,
                notificationId = parentId.toInt(),
                notificationTypeString = type,
                courseTitle = "Test Course",
                containerTitle = "random",
                targetString = "{}",
                conversationTypeString = null
            )
        )
        dao.insertCommunicationMessage(
            CommunicationMessageEntity(
                communicationParentId = parentId,
                text = "old",
                authorId = "5",
                authorName = "Markus Paulsen",
                authorImageUrl = null,
                date = Clock.System.now()
            )
        )
    }

    private fun newPostNotification(postId: Long) = CommunicationArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            notificationId = postId,
            courseId = 3L,
            creationDate = Clock.System.now(),
            category = NotificationCategory.COMMUNICATION,
            parameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                postMarkdownContent = "post text",
                channelName = "random",
                channelType = "channel",
                postId = postId,
                authorId = 5L,
                authorName = "Markus Paulsen",
                channelId = 11L
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )
}
