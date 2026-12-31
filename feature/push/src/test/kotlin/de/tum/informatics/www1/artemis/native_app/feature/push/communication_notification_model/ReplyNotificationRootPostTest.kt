package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.getNotificationPlaceholders
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Reply notifications and mentions in replies must be grouped by and navigate to the root post of the thread.
 * The ids are taken from a real notification: root post 51 and reply 17 in conversation 11 of course 3.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ReplyNotificationRootPostTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val thread = PushCommunicationKey(PushCommunicationKind.THREAD, 51)
    private val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11)

    @After
    fun tearDown() {
        databaseProvider.database.close()
    }

    @Test
    fun `reply notification is grouped by and targets the root post`() = runTest {
        val key = insert(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17))

        assertEquals(thread, key)
        assertEquals(51L, dao.getCommunication(thread.kind, thread.id).target.postId)
        assertNull(dao.findCommunication(PushCommunicationKind.THREAD, 17))
    }

    @Test
    fun `replies of a thread share one notification`() = runTest {
        insert(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17))
        insert(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 18))

        assertEquals(2, dao.getCommunicationMessages(thread.kind, thread.id).size)
    }

    @Test
    fun `the post and its replies are separate notifications of the conversation and the thread`() = runTest {
        insert(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION))
        insert(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17))

        assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(1, dao.getCommunicationMessages(thread.kind, thread.id).size)
        assertEquals(51L, dao.getCommunication(thread.kind, thread.id).target.postId)
    }

    @Test
    fun `reply placeholders contain the posting id before the root post id`() {
        val placeholders = notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17)
            .getNotificationPlaceholders()

        assertEquals("17", placeholders[10])
        assertEquals("51", placeholders[11])
    }

    @Test
    fun `mention in a reply shows the reply text`() = runTest {
        assertEquals(thread, insert(notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, replyId = 17)))

        assertEquals("reply text", dao.getCommunicationMessages(thread.kind, thread.id).single().text)
        assertEquals(51L, dao.getCommunication(thread.kind, thread.id).target.postId)
    }

    @Test
    fun `mention in a post shows the post text`() = runTest {
        assertEquals(conversation, insert(notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, replyId = null)))

        assertEquals("post text", dao.getCommunicationMessages(conversation.kind, conversation.id).single().text)
    }

    @Test
    fun `reply without root post is skipped`() = runTest {
        val key = insert(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17, postId = null))

        assertNull(key)
        assertEquals(emptyList(), dao.getCommunications())
    }

    @Test
    fun `own post is skipped`() = runTest {
        val key = dao.insertNotification(
            artemisNotification = notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION),
            generateNotificationId = { 1 },
            isPostFromAppUser = { true }
        )

        assertNull(key)
    }

    private suspend fun insert(notification: ArtemisNotification<CommunicationNotificationType>): PushCommunicationKey? {
        return dao.insertNotification(
            artemisNotification = notification,
            generateNotificationId = { 1 },
            isPostFromAppUser = { false }
        )
    }

    private fun notification(
        type: CommunicationNotificationType,
        replyId: Long? = null,
        postId: Long? = 51
    ): ArtemisNotification<CommunicationNotificationType> {
        val isReply = type is ReplyPostCommunicationNotificationType
        return CommunicationArtemisNotification(
            courseNotificationDTO = CourseNotificationDTO(
                notificationType = type,
                notificationId = replyId ?: 1L,
                courseId = 3L,
                creationDate = Clock.System.now(),
                category = NotificationCategory.COMMUNICATION,
                flatParameters = CourseNotificationParameters(
                    courseTitle = "Test Course",
                    postMarkdownContent = "post text",
                    channelName = "random",
                    channelType = "channel",
                    postId = postId,
                    authorId = 5L,
                    authorName = "Markus Paulsen",
                    channelId = 11L,
                    postAuthorName = "Markus Paulsen",
                    replyMarkdownContent = if (isReply) "reply text" else null,
                    replyAuthorName = if (isReply) "Markus Paulsen" else null,
                    replyAuthorId = if (isReply) 5L else null,
                    replyId = replyId
                ),
                status = NotificationStatus.UNSEEN
            ),
            version = 1
        )
    }
}
