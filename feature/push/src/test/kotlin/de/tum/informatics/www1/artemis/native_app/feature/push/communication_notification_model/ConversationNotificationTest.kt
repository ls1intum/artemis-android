package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.every
import kotlinx.coroutines.test.runTest
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/**
 * Top-level messages are shown as one notification per conversation, replies as one notification per thread.
 * Course 3, conversation 11 with the root post 51. Conversation 51 is used to check that the kinds do not collide.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationNotificationTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val account = Account(id = 5L, name = "Markus Paulsen", username = "ge12abc")

    private var cachedAccount: Account? = account

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } answers { cachedAccount }
    }

    private val artemisImageProvider: ArtemisImageProvider = mockk {
        coEvery { loadArtemisImage(any(), any()) } returns mockk<ErrorResult>(relaxed = true)
    }

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    /**
     * The session the notifications are received for.
     */
    private val token: SessionToken = runBlocking { sessions.login() }.token

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService,
        sessionGate = sessions.gate,
        shortcutPublisher = mockk(relaxed = true) {
            every { push(any()) } returns true
            every { find(any()) } returns null
        }
    )

    private val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11)
    private val thread = PushCommunicationKey(PushCommunicationKind.THREAD, 51)

    @After
    fun tearDown() {
        databaseProvider.database.close()
    }

    @Test
    fun `notifications are classified by their type and the raw reply id`() {
        assertEquals(conversation, PushCommunicationKey.from(dto(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION)))
        assertEquals(conversation, PushCommunicationKey.from(dto(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION)))
        assertEquals(conversation, PushCommunicationKey.from(dto(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION)))
        assertEquals(conversation, PushCommunicationKey.from(dto(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, replyId = 0)))
        assertEquals(thread, PushCommunicationKey.from(dto(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, replyId = 17)))
        assertEquals(thread, PushCommunicationKey.from(dto(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17)))
        assertEquals(
            PushCommunicationKey(PushCommunicationKind.CHANNEL_MANAGEMENT, -11),
            PushCommunicationKey.from(dto(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION))
        )

        assertNull(PushCommunicationKey.from(dto(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, channelId = null)))
        assertNull(PushCommunicationKey.from(dto(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, channelId = 0)))
        assertNull(PushCommunicationKey.from(dto(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, replyId = 17, postId = null)))
        assertNull(PushCommunicationKey.from(dto(GeneralNotificationType.NEW_EXERCISE_NOTIFICATION)))
    }

    @Test
    fun `top-level messages of a conversation are one notification`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "first"))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52, text = "second"))
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 53, text = "mention"))

        val stored = dao.getCommunication(conversation.kind, conversation.id)
        assertEquals(listOf(stored.notificationId), activeNotifications().map { it.id })

        val style = messagingStyle(posted(stored))
        assertEquals(listOf("first", "second", "mention"), style.messages.map { it.text.toString() })
        // The title names the channel only, the course is in the header of the group of the course.
        assertEquals("random", style.conversationTitle.toString())
        // The notification of a conversation opens the conversation itself.
        assertEquals(-1L, stored.target.postId)
        assertEquals(11L, stored.target.conversationId)
    }

    @Test
    fun `replies are one notification per thread titled as reply`() = runTest {
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 51, replyId = 18))

        val stored = dao.getCommunication(thread.kind, thread.id)
        assertEquals(listOf(stored.notificationId), activeNotifications().map { it.id })
        val style = messagingStyle(posted(stored))
        assertEquals(2, style.messages.size)
        assertEquals("Re: random", style.conversationTitle.toString())
    }

    @Test
    fun `conversation and thread with the same id are separate notifications with separate actions`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 60, channelId = 51))
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))

        val conversation51 = dao.getCommunication(PushCommunicationKind.CONVERSATION, 51)
        val thread51 = dao.getCommunication(PushCommunicationKind.THREAD, 51)
        assertNotEquals(conversation51.notificationId, thread51.notificationId)

        val conversationIntents = actionIntents(posted(conversation51))
        val threadIntents = actionIntents(posted(thread51))
        assertEquals(4, conversationIntents.size)
        conversationIntents.zip(threadIntents).forEach { (conversationIntent, threadIntent) ->
            assertFalse(conversationIntent.filterEquals(threadIntent))
            assertEquals(PushCommunicationKind.CONVERSATION.name, conversationIntent.getStringExtra(BaseCommunicationNotificationReceiver.KIND))
            assertEquals(PushCommunicationKind.THREAD.name, threadIntent.getStringExtra(BaseCommunicationNotificationReceiver.KIND))
            assertEquals(51L, conversationIntent.getLongExtra(BaseCommunicationNotificationReceiver.PARENT_ID, 0))
            assertEquals(
                conversation51.notificationId,
                conversationIntent.getIntExtra(BaseCommunicationNotificationReceiver.NOTIFICATION_ID, 0)
            )
        }

        manager.deleteCommunication(conversation51.key)

        assertNull(dao.findCommunication(PushCommunicationKind.CONVERSATION, 51))
        assertNotNull(dao.findCommunication(PushCommunicationKind.THREAD, 51))
        assertEquals(listOf(thread51.notificationId), activeNotifications().map { it.id })
    }

    @Test
    fun `announcement notifications offer no reply but can be marked as read and muted`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 60, channelId = 12))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 61, channelId = 11))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 62, channelId = 11))

        val announcements = posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 11))
        assertEquals(2, announcements.actions.size)
        assertTrue(announcements.actions.none { !it.remoteInputs.isNullOrEmpty() })

        // A regular conversation keeps the reply action, a thread answers the announcement in its thread.
        val regular = posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 12))
        assertEquals(3, regular.actions.size)
        assertEquals(1, regular.actions.count { !it.remoteInputs.isNullOrEmpty() })
    }

    @Test
    fun `clearing a conversation removes its messages and threads only`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, postId = null, notificationId = 90))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 70, channelId = 12))
        val otherConversation = dao.getCommunication(PushCommunicationKind.CONVERSATION, 12)

        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)

        assertNull(dao.findCommunication(PushCommunicationKind.THREAD, 51))
        assertNull(dao.findCommunication(PushCommunicationKind.CHANNEL_MANAGEMENT, -100))
        assertNull(dao.findCommunication(PushCommunicationKind.CONVERSATION, 11))
        assertNotNull(dao.findCommunication(PushCommunicationKind.CONVERSATION, 12))
        assertEquals(listOf(otherConversation.notificationId), activeNotifications().map { it.id })

        // Nothing left to clear.
        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)
        assertEquals(1, dao.getCommunications().size)
    }

    @Test
    fun `a stale action does not delete the communication that was created again`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val old = dao.getCommunication(conversation.kind, conversation.id)
        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
        val new = dao.getCommunication(conversation.kind, conversation.id)

        manager.deleteCommunication(conversation, old.notificationId)

        assertEquals(new, dao.findCommunication(conversation.kind, conversation.id))
        assertEquals(listOf(new.notificationId), activeNotifications().map { it.id })
        assertFalse(manager.hasCommunication(conversation, old.notificationId))
        assertTrue(manager.hasCommunication(conversation, new.notificationId))
    }

    @Test
    fun `own replies are shown as messages of the user`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )
        val stored = dao.getCommunication(conversation.kind, conversation.id)

        manager.addSelfMessage(token, conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())

        val style = messagingStyle(posted(stored))
        assertEquals("Markus Paulsen", style.user.name.toString())
        assertEquals("5", style.user.key)
        assertFalse(style.isGroupConversation)
        assertEquals("Other Person", style.conversationTitle.toString())
        assertEquals("Other Person", style.messages.first().person?.name.toString())
        assertEquals("my answer", style.messages.last().text.toString())
        assertNull(style.messages.last().person)
    }

    @Test
    fun `the number of a notification counts the stored messages of other persons`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        assertEquals(1, posted(stored).number)

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 53))
        assertEquals(3, posted(stored).number)

        // A reply of the user from the notification is no new message.
        manager.addSelfMessage(token, conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())
        assertEquals(3, posted(stored).number)
    }

    @Test
    fun `without the account the number is not guessed`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        manager.addSelfMessage(token, conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())

        cachedAccount = null
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))

        val posted = posted(stored)
        assertEquals(0, posted.number)
        // The newest message of another person cannot be told from the reply of the user, no sender is named.
        assertEquals("random", posted.publicVersion?.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString())
    }

    @Test
    fun `the number of a notification also counts the messages that are no longer shown`() = runTest {
        (1..30).forEach { index ->
            manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 100L + index))
        }

        assertEquals(30, posted(dao.getCommunication(conversation.kind, conversation.id)).number)
    }

    @Test
    fun `own replies are not added to a notification that was cleared or replaced`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val old = dao.getCommunication(conversation.kind, conversation.id)
        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)

        manager.addSelfMessage(token, conversation, old.notificationId, "5", "Markus Paulsen", null, "too late", Clock.System.now())
        assertEquals(emptyList(), dao.getCommunications())

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
        manager.addSelfMessage(token, conversation, old.notificationId, "5", "Markus Paulsen", null, "too late", Clock.System.now())
        assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
    }

    @Test
    fun `the user has a name when the account is unknown or has no name`() = runTest {
        cachedAccount = null
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        assertEquals("You", messagingStyle(posted(stored)).user.name.toString())

        cachedAccount = Account(id = 5L, name = " ")
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
        assertEquals("You", messagingStyle(posted(stored)).user.name.toString())
    }

    @Test
    fun `only the latest messages are prepared`() = runTest {
        (1..30).forEach { index ->
            // Only the images for the last notification are checked.
            if (index == 30) clearMocks(artemisImageProvider, answers = false)
            manager.popNotification(
                token,
                notification(
                    StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                    postId = 100L + index,
                    text = "message $index",
                    authorImageUrl = "/images/$index.png"
                )
            )
        }
        val stored = dao.getCommunication(conversation.kind, conversation.id)

        val texts = messagingStyle(posted(stored)).messages.map { it.text.toString() }
        assertEquals((6..30).map { "message $it" }, texts)
        coVerify(exactly = 0) { artemisImageProvider.loadArtemisImage(any(), "/images/1.png") }
        coVerify(atLeast = 1) { artemisImageProvider.loadArtemisImage(any(), "/images/30.png") }
    }

    @Test
    fun `clearing does not wait for a notification whose images are still loading`() = runBlocking {
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        coEvery { artemisImageProvider.loadArtemisImage(any(), "/images/slow.png") } coAnswers {
            loading.complete(Unit)
            release.await()
            mockk<ErrorResult>(relaxed = true)
        }

        val pop = launch(Dispatchers.IO) {
            manager.popNotification(
                token,
                notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, authorImageUrl = "/images/slow.png")
            )
        }
        withTimeout(5_000) { loading.await() }
        withTimeout(5_000) { manager.deleteConversationCommunications(courseId = 3, conversationId = 11) }
        release.complete(Unit)
        pop.join()

        // The notification that was prepared for the cleared conversation is not posted anymore.
        assertEquals(emptyList(), activeNotifications())
        assertEquals(emptyList(), dao.getCommunications())
    }

    /**
     * The notifications of the communications, without the summaries of their courses (see NotificationGroupSummaryTest).
     */
    private fun activeNotifications() =
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.tag == null }

    private fun posted(communication: PushCommunicationEntity): Notification =
        activeNotifications().single { it.id == communication.notificationId }.notification

    private fun messagingStyle(notification: Notification): NotificationCompat.MessagingStyle =
        assertNotNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification))

    /**
     * The intents of the reply, mark as read and mute actions and of the delete intent.
     */
    private fun actionIntents(notification: Notification): List<Intent> =
        (notification.actions.map { it.actionIntent } + notification.deleteIntent)
            .map { shadowOf(it).savedIntent }

    private fun dto(
        type: de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationType,
        postId: Long? = 51,
        replyId: Long? = null,
        channelId: Long? = 11,
        courseId: Long = 3,
        notificationId: Long = 1,
        text: String = "text",
        channelType: String = "channel",
        channelName: String = "random",
        authorImageUrl: String? = null
    ) = CourseNotificationDTO(
        notificationType = type,
        notificationId = notificationId,
        courseId = courseId,
        creationDate = Clock.System.now(),
        category = NotificationCategory.COMMUNICATION,
        parameters = CourseNotificationParameters(
            courseTitle = "Test Course",
            postMarkdownContent = text,
            channelName = channelName,
            channelType = channelType,
            postId = postId,
            authorId = 6L,
            authorName = "Other Person",
            authorImageUrl = authorImageUrl,
            channelId = channelId,
            postAuthorName = "Other Person",
            replyMarkdownContent = if (replyId != null) text else null,
            replyAuthorName = "Other Person",
            replyAuthorId = 6L,
            replyImageUrl = authorImageUrl,
            replyId = replyId,
            channelModerator = "Other Person"
        ),
        status = NotificationStatus.UNSEEN
    )

    private fun notification(
        type: CommunicationNotificationType,
        postId: Long?,
        replyId: Long? = null,
        channelId: Long = 11,
        courseId: Long = 3,
        notificationId: Long = postId ?: 1,
        text: String = "text",
        channelType: String = "channel",
        channelName: String = "random",
        authorImageUrl: String? = null
    ) = CommunicationArtemisNotification(
        courseNotificationDTO = dto(
            type = type,
            postId = postId,
            replyId = replyId,
            channelId = channelId,
            courseId = courseId,
            notificationId = notificationId,
            text = text,
            channelType = channelType,
            channelName = channelName,
            authorImageUrl = authorImageUrl
        ),
        version = 1
    )
}
