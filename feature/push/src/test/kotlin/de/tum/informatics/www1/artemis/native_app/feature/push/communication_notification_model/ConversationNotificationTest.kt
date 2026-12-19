package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.save.SaveMessageReceiver
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService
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
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "first"))
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52, text = "second"))
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 53, text = "mention"))

        val stored = dao.getCommunication(conversation.kind, conversation.id)
        assertEquals(listOf(stored.notificationId), activeNotifications().map { it.id })

        val style = messagingStyle(posted(stored))
        assertEquals(listOf("first", "second", "mention"), style.messages.map { it.text.toString() })
        // The messages of a conversation are its top-level posts.
        assertEquals(listOf(51L, 52L, 53L), dao.getCommunicationMessages(conversation.kind, conversation.id).map { it.postId })
        // The custom views show the conversation, the one line rows of a collapsed group show the sender instead.
        assertEquals("", style.conversationTitle.toString())
        assertFalse(style.isGroupConversation)
        val expanded = expandedView(posted(stored))
        assertEquals("random (Test Course)", expanded.text(R.id.push_notification_conversation))
        assertEquals("Other Person", expanded.text(R.id.push_notification_sender))
        assertEquals("mention", expanded.text(R.id.push_notification_text))
        assertEquals("mention", collapsedView(posted(stored)).text(R.id.push_notification_text))
        // The notification of a conversation opens the conversation itself.
        assertEquals(-1L, stored.target.postId)
        assertEquals(11L, stored.target.conversationId)
    }

    @Test
    fun `replies are one notification per thread titled as reply`() = runTest {
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 51, replyId = 18))

        val stored = dao.getCommunication(thread.kind, thread.id)
        assertEquals(listOf(stored.notificationId), activeNotifications().map { it.id })
        val style = messagingStyle(posted(stored))
        assertEquals(2, style.messages.size)
        // The messages of a thread are its replies, not the root post.
        assertEquals(listOf(17L, 18L), dao.getCommunicationMessages(thread.kind, thread.id).map { it.postId })
        assertEquals("Re: random (Test Course)", expandedView(posted(stored)).text(R.id.push_notification_conversation))
    }

    @Test
    fun `conversation and thread with the same id are separate notifications with separate actions`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 60, channelId = 51))
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))

        val conversation51 = dao.getCommunication(PushCommunicationKind.CONVERSATION, 51)
        val thread51 = dao.getCommunication(PushCommunicationKind.THREAD, 51)
        assertNotEquals(conversation51.notificationId, thread51.notificationId)

        val conversationIntents = actionIntents(posted(conversation51))
        val threadIntents = actionIntents(posted(thread51))
        assertEquals(5, conversationIntents.size)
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
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 60, channelId = 12))
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 61, channelId = 11))
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 62, channelId = 11))

        val announcements = posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 11))
        assertEquals(3, announcements.actions.size)
        assertTrue(announcements.actions.none { !it.remoteInputs.isNullOrEmpty() })

        // A regular conversation keeps the reply action, a thread answers the announcement in its thread.
        val regular = posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 12))
        assertEquals(4, regular.actions.size)
        assertEquals(1, regular.actions.count { !it.remoteInputs.isNullOrEmpty() })

        // The expanded view offers the same actions itself, because it hides the system actions.
        assertEquals(View.GONE, expandedView(announcements).visibility(R.id.push_notification_action_reply))
        assertEquals(View.VISIBLE, expandedView(announcements).visibility(R.id.push_notification_action_mark_as_read))
        assertEquals(View.VISIBLE, expandedView(announcements).visibility(R.id.push_notification_action_mute))
        assertEquals(View.VISIBLE, expandedView(announcements).visibility(R.id.push_notification_action_save))
        assertEquals(View.VISIBLE, expandedView(regular).visibility(R.id.push_notification_action_reply))
    }

    @Test
    fun `clearing a conversation removes its messages and threads only`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, postId = null, notificationId = 90))
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 70, channelId = 12))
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
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val old = dao.getCommunication(conversation.kind, conversation.id)
        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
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
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat")
        )
        val stored = dao.getCommunication(conversation.kind, conversation.id)

        manager.addSelfMessage(conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())

        val style = messagingStyle(posted(stored))
        assertEquals("Markus Paulsen", style.user.name.toString())
        assertEquals("5", style.user.key)
        assertFalse(style.isGroupConversation)
        assertEquals("Other Person", style.messages.first().person?.name.toString())
        assertEquals("my answer", style.messages.last().text.toString())
        assertNull(style.messages.last().person)
        // The custom views keep showing the message of the other person, the own answer does not replace it.
        val expanded = expandedView(posted(stored))
        assertEquals("Test Course", expanded.text(R.id.push_notification_conversation))
        assertEquals("Other Person", expanded.text(R.id.push_notification_sender))
        assertEquals("text", expanded.text(R.id.push_notification_text))
        // The own answer has no post id yet, save keeps saving the message that is shown.
        assertNull(dao.getCommunicationMessages(conversation.kind, conversation.id).last().postId)
        assertEquals(51L, saveIntent(posted(stored)).getLongExtra(SaveMessageReceiver.POST_ID, 0))
    }

    @Test
    fun `own replies are not added to a notification that was cleared or replaced`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val old = dao.getCommunication(conversation.kind, conversation.id)
        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)

        manager.addSelfMessage(conversation, old.notificationId, "5", "Markus Paulsen", null, "too late", Clock.System.now())
        assertEquals(emptyList(), dao.getCommunications())

        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
        manager.addSelfMessage(conversation, old.notificationId, "5", "Markus Paulsen", null, "too late", Clock.System.now())
        assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
    }

    @Test
    fun `the user has a name when the account is unknown or has no name`() = runTest {
        cachedAccount = null
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        assertEquals("You", messagingStyle(posted(stored)).user.name.toString())

        cachedAccount = Account(id = 5L, name = " ")
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
        assertEquals("You", messagingStyle(posted(stored)).user.name.toString())
    }

    @Test
    fun `only the latest messages are prepared`() = runTest {
        (1..30).forEach { index ->
            // Only the images for the last notification are checked.
            if (index == 30) clearMocks(artemisImageProvider, answers = false)
            manager.popNotification(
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

    @Test
    fun `the actions of the expanded view send the intents of the system actions`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        val posted = posted(stored)
        val expanded = expandedView(posted)
        val application = shadowOf(context as android.app.Application)

        expanded.findViewById<View>(R.id.push_notification_action_mark_as_read).performClick()
        assertSameIntent(shadowOf(posted.actions[1].actionIntent).savedIntent, application.broadcastIntents.last())

        expanded.findViewById<View>(R.id.push_notification_action_mute).performClick()
        assertSameIntent(shadowOf(posted.actions[3].actionIntent).savedIntent, application.broadcastIntents.last())

        expanded.findViewById<View>(R.id.push_notification_action_save).performClick()
        val saved = application.broadcastIntents.last()
        assertSameIntent(saveIntent(posted), saved)
        assertEquals(51L, saved.getLongExtra(SaveMessageReceiver.POST_ID, 0))

        // A custom view cannot take text input, its reply opens the conversation like a tap on the notification and
        // marks the tap, so that the notification is cleared.
        expanded.findViewById<View>(R.id.push_notification_action_reply).performClick()
        val opened = assertNotNull(application.nextStartedActivity)
        assertEquals(shadowOf(posted.contentIntent).savedIntent.data, opened.data)
        assertEquals(
            CommunicationNotificationTap.Tap.Communication(conversation, stored.notificationId),
            CommunicationNotificationTap.consume(opened)
        )
    }

    @Test
    fun `the views show an image also without a profile image of the sender`() = runTest {
        // The sender has no profile image, the app icon stands in.
        manager.popNotification(
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, authorImageUrl = null)
        )
        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))

        val image = expandedView(posted).findViewById<android.widget.ImageView>(R.id.push_notification_image)
        assertNotNull(image.drawable)
        assertNotNull(collapsedView(posted).findViewById<android.widget.ImageView>(R.id.push_notification_image).drawable)
    }

    @Test
    fun `an announcement shows the announcement line and pops up with the collapsed view`() = runTest {
        manager.popNotification(
            notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 61, text = "exam moved")
        )
        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))

        assertEquals("New Announcement (Test Course)", expandedView(posted).text(R.id.push_notification_conversation))
        @Suppress("DEPRECATION")
        val headsUp = posted.headsUpContentView.apply(context, FrameLayout(context))
        assertEquals("exam moved", headsUp.text(R.id.push_notification_text))
        assertEquals("Other Person: exam moved", posted.tickerText.toString())
    }

    @Test
    @Config(sdk = [30])
    fun `before Android 12 the notification is shown without custom views`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "first"))
        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))

        @Suppress("DEPRECATION")
        run {
            assertNull(posted.contentView)
            assertNull(posted.bigContentView)
            assertNull(posted.headsUpContentView)
        }
        // Android 11 shows only the first three actions, so saving comes before muting, which the app also offers.
        assertEquals(
            listOf(
                R.string.push_notification_action_reply,
                R.string.push_notification_action_mark_as_read,
                R.string.push_notification_action_save,
                R.string.push_notification_action_mute
            ).map(context::getString),
            posted.actions.map { it.title.toString() }
        )
        assertEquals(listOf("first"), messagingStyle(posted).messages.map { it.text.toString() })
        assertEquals("Other Person: first", posted.tickerText.toString())
    }

    private fun assertSameIntent(expected: Intent, actual: Intent) {
        assertEquals(expected.component, actual.component)
        assertEquals(expected.identifier, actual.identifier)
        listOf(
            BaseCommunicationNotificationReceiver.KIND,
            BaseCommunicationNotificationReceiver.PARENT_ID,
            BaseCommunicationNotificationReceiver.NOTIFICATION_ID
        ).forEach { key ->
            @Suppress("DEPRECATION")
            assertEquals(expected.extras?.get(key), actual.extras?.get(key), key)
        }
    }

    /**
     * The expanded and collapsed custom views of the notification, as the system shows them.
     */
    @Suppress("DEPRECATION")
    private fun expandedView(notification: Notification): View =
        notification.bigContentView.apply(context, FrameLayout(context))

    @Suppress("DEPRECATION")
    private fun collapsedView(notification: Notification): View =
        notification.contentView.apply(context, FrameLayout(context))

    private fun View.text(viewId: Int): String = findViewById<TextView>(viewId).text.toString()

    private fun View.visibility(viewId: Int): Int = findViewById<View>(viewId).visibility

    /**
     * The notifications of the communications, without the summaries of their courses (see NotificationGroupSummaryTest).
     */
    private fun activeNotifications() =
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.tag == null }

    private fun posted(communication: PushCommunicationEntity): Notification =
        activeNotifications().single { it.id == communication.notificationId }.notification

    private fun messagingStyle(notification: Notification): NotificationCompat.MessagingStyle =
        assertNotNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification))

    @Test
    fun `a message stored without a post id offers no save action`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        // The message as stored by the app before version 18 of the app database.
        dao.deleteCommunication(conversation.kind, conversation.id)
        dao.insertPushCommunication(stored)
        dao.insertCommunicationMessage(
            CommunicationMessageEntity(
                communicationKind = conversation.kind,
                communicationParentId = conversation.id,
                text = "old",
                authorId = "6",
                authorName = "Other Person",
                authorImageUrl = null,
                date = Clock.System.now()
            )
        )
        manager.addSelfMessage(conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())

        val posted = posted(stored)
        assertEquals(3, posted.actions.size)
        assertEquals(View.GONE, expandedView(posted).visibility(R.id.push_notification_action_save))
    }

    private fun saveIntent(notification: Notification): Intent =
        notification.actions
            .map { shadowOf(it.actionIntent).savedIntent }
            .single { it.component?.className == SaveMessageReceiver::class.java.name }

    /**
     * The intents of the reply, mark as read, save and mute actions and of the delete intent.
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
            channelName = "random",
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
            authorImageUrl = authorImageUrl
        ),
        version = 1
    )
}
