package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.test.core.app.ApplicationProvider
import coil3.asImage
import coil3.request.ErrorResult
import coil3.request.SuccessResult
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService.AuthenticationData
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ConversationBubbleExtras
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.time.Clock

/**
 * Notifications of conversations can be opened as a bubble that shows the conversation. Course 3, conversation 11.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationBubbleTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val authentication = MutableStateFlow<AuthenticationData>(AuthenticationData.LoggedIn("token", "ge12abc"))

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } returns Account(id = 5L, name = "Markus Paulsen", username = "ge12abc")
    }

    private val serverConfigurationService: ServerConfigurationService = mockk {
        every { serverUrl } returns flowOf("https://artemis.example.com/")
    }

    private val artemisImageProvider: ArtemisImageProvider = mockk {
        coEvery { loadArtemisImage(any(), any()) } returns mockk<ErrorResult>(relaxed = true)
    }

    private val publisher = FakeShortcutPublisher()

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService,
        accountService = mockk { every { authenticationData } returns authentication },
        serverConfigurationService = serverConfigurationService,
        shortcutPublisher = publisher
    )

    private val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11)

    private val scope = notificationAccountScope("ge12abc", "https://artemis.example.com/")

    @After
    fun tearDown() {
        databaseProvider.database.close()
    }

    @Test
    fun `conversations carry bubble metadata`() = runTest {
        manager.popNotification(
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )
        assertBubble(posted(dao.getCommunication(conversation.kind, conversation.id)), conversationId = 11)

        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 60, channelId = 12))
        assertBubble(posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 12)), conversationId = 12)

        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 70, channelId = 13, channelType = "groupChat"))
        assertBubble(posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 13)), conversationId = 13)
    }

    @Test
    fun `a direct message with an avatar carries bubble metadata`() = runTest {
        val avatar = Bitmap.createBitmap(24, 24, Bitmap.Config.ARGB_8888)
        coEvery { artemisImageProvider.loadArtemisImage(any(), "/images/avatar.png") } returns mockk<SuccessResult> {
            every { image } returns avatar.asImage()
        }

        manager.popNotification(
            notification(
                StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                postId = 51,
                channelType = "oneToOneChat",
                channelName = "Other Person",
                authorImageUrl = "/images/avatar.png"
            )
        )

        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertBubble(posted, conversationId = 11)
        // The bubble shows the avatar of the other person, like the shortcut.
        val icon = assertNotNull(posted.bubbleMetadata?.icon)
        assertNotEquals(Icon.TYPE_RESOURCE, icon.type)
        val drawn = assertIs<BitmapDrawable>(icon.loadDrawable(context)).bitmap
        assertEquals(avatar.width, drawn.width)
        assertEquals(avatar.height, drawn.height)
    }

    @Test
    fun `without an avatar the bubble and the shortcut show the launcher icon`() = runTest {
        // The library test has no launcher icon of its own.
        val launcherIcon = android.R.drawable.sym_def_app_icon
        context.applicationInfo.icon = launcherIcon

        manager.popNotification(
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 60, channelId = 12, channelType = "groupChat"))

        listOf(11L, 12L).forEach { conversationId ->
            val icon = assertNotNull(posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, conversationId)).bubbleMetadata?.icon)
            assertEquals(Icon.TYPE_RESOURCE, icon.type)
            assertEquals(launcherIcon, icon.resId)
        }
        publisher.pushed.forEach { shortcut -> assertEquals(launcherIcon, shortcut.icon().resId) }
        assertEquals(2, publisher.pushed.size)
    }

    @Test
    fun `only the notification of the conversation bubbles, not those of its threads`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))

        // The thread keeps the shortcut of its conversation, but a second bubble would show the same conversation.
        val thread = posted(dao.getCommunication(PushCommunicationKind.THREAD, 51))
        assertEquals("conversation-$scope-3-11", thread.shortcutId)
        assertNull(thread.bubbleMetadata)
        assertBubble(posted(dao.getCommunication(conversation.kind, conversation.id)), conversationId = 11)
    }

    @Test
    fun `announcements and channel management have no bubble`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, postId = null, notificationId = 90))

        val shown = activeNotifications()
        assertEquals(2, shown.size)
        shown.forEach { notification -> assertNull(notification.notification.bubbleMetadata) }
    }

    @Test
    fun `a conversation without shortcut has no bubble`() = runTest {
        // The system only shows a notification as a bubble if it is a conversation backed by a shortcut.
        publisher.accepts = false
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        assertNull(posted(dao.getCommunication(conversation.kind, conversation.id)).bubbleMetadata)

        publisher.accepts = true
        publisher.failure = IllegalStateException("locked")
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 60, channelId = 12))
        assertNull(posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 12)).bubbleMetadata)
    }

    @Test
    fun `silent updates do not auto-expand the bubble`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)

        manager.addSelfMessage(conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())
        val updated = posted(stored)
        assertEquals(listOf("text", "my answer"), messagingStyle(updated).messages.map { it.text.toString() })
        assertSilentBubble(updated)

        manager.repopNotification(conversation)
        val repopped = posted(stored)
        assertNotSame(updated, repopped)
        assertSilentBubble(repopped)
    }

    @Test
    fun `a raised class reposts the conversation with its bubble`() = runTest {
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val chat = posted(dao.getCommunication(conversation.kind, conversation.id))

        // The same post also mentions the user.
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 51))

        val mention = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertNotSame(chat, mention)
        assertBubble(mention, conversationId = 11)
    }

    @Test
    fun `a revealed announcement reposts the conversation without bubble`() = runTest {
        manager.popNotification(notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 51))
        assertBubble(posted(dao.getCommunication(conversation.kind, conversation.id)), conversationId = 11)

        // The mention was an announcement, announcements are no conversations.
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))

        val announcement = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertNull(announcement.shortcutId)
        assertNull(announcement.bubbleMetadata)
    }

    @Test
    fun `bubble intents of different conversations never collide`() = runTest {
        // Two accounts on the same server whose shortcut ids of the same conversation share their hash code.
        val usernameA = "ge04468"
        val usernameB = "ge10207"
        val scopeA = notificationAccountScope(usernameA, "https://artemis.example.com/")
        val scopeB = notificationAccountScope(usernameB, "https://artemis.example.com/")
        val shortcutIdA = "conversation-$scopeA-3-11"
        val shortcutIdB = "conversation-$scopeB-3-11"
        assertNotEquals(shortcutIdA, shortcutIdB)
        assertEquals(shortcutIdA.hashCode(), shortcutIdB.hashCode())

        authentication.value = AuthenticationData.LoggedIn("tokenA", usernameA)
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val bubbleA = assertNotNull(posted(dao.getCommunication(conversation.kind, conversation.id)).bubbleMetadata).intent
        authentication.value = AuthenticationData.LoggedIn("tokenB", usernameB)
        manager.popNotification(notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 61))
        val bubbleB = assertNotNull(posted(dao.getCommunication(conversation.kind, conversation.id)).bubbleMetadata).intent

        assertNotEquals(bubbleA, bubbleB)
        // The bubble of the first account still opens the conversation of the first account.
        assertEquals(scopeA, savedIntent(bubbleA).getStringExtra(ConversationBubbleExtras.ACCOUNT_SCOPE))
        assertEquals(scopeB, savedIntent(bubbleB).getStringExtra(ConversationBubbleExtras.ACCOUNT_SCOPE))
    }

    private fun assertBubble(notification: Notification, conversationId: Long) {
        val bubble = assertNotNull(notification.bubbleMetadata)
        assertEquals(600, bubble.desiredHeight)
        assertFalse(bubble.autoExpandBubble)
        assertFalse(bubble.isNotificationSuppressed)
        val intent = savedIntent(bubble.intent)
        assertEquals(NotificationTargetManager.CONVERSATION_BUBBLE_ACTIVITY_CLASS_NAME, intent.component?.className)
        assertEquals(context.packageName, intent.component?.packageName)
        // The bubble activity reads the ids as longs.
        assertEquals(3L, intent.getLongExtra(ConversationBubbleExtras.COURSE_ID, 0L))
        assertEquals(conversationId, intent.getLongExtra(ConversationBubbleExtras.CONVERSATION_ID, 0L))
        assertEquals(scope, intent.getStringExtra(ConversationBubbleExtras.ACCOUNT_SCOPE))
        assertEquals(notification.shortcutId, intent.identifier)
        // A bubble can only be shown with a mutable intent.
        assertFalse(shadowOf(bubble.intent).isImmutable)
    }

    private fun assertSilentBubble(notification: Notification) {
        val bubble = assertNotNull(notification.bubbleMetadata)
        assertFalse(bubble.autoExpandBubble)
        assertFalse(bubble.isNotificationSuppressed)
    }

    private fun messagingStyle(notification: Notification): NotificationCompat.MessagingStyle =
        assertNotNull(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification))

    /**
     * ShortcutInfoCompat has no public getter for its icon, the system reads it when the shortcut is published.
     */
    private fun ShortcutInfoCompat.icon(): IconCompat =
        ShortcutInfoCompat::class.java.getDeclaredField("mIcon").apply { isAccessible = true }.get(this) as IconCompat

    private fun savedIntent(pendingIntent: PendingIntent?): Intent =
        shadowOf(assertNotNull(pendingIntent)).savedIntent

    /**
     * The notifications of the communications, without the summaries of their courses.
     */
    private fun activeNotifications(): List<StatusBarNotification> =
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.tag == null }

    private fun posted(communication: PushCommunicationEntity): Notification =
        assertNotNull(activeNotifications().singleOrNull { it.id == communication.notificationId }).notification

    private class FakeShortcutPublisher : ShortcutPublisher {
        val pushed = mutableListOf<ShortcutInfoCompat>()
        var failure: RuntimeException? = null
        var accepts = true

        override fun push(shortcut: ShortcutInfoCompat): Boolean {
            failure?.let { throw it }
            if (accepts) pushed += shortcut
            return accepts
        }

        override fun find(id: String): ShortcutInfoCompat? = null

        override fun remove(ids: List<String>) = Unit

        override fun removeWithPrefix(prefix: String) = Unit
    }

    private fun notification(
        type: CommunicationNotificationType,
        postId: Long?,
        replyId: Long? = null,
        channelId: Long = 11,
        notificationId: Long = postId ?: 1,
        channelType: String? = "channel",
        channelName: String? = "random",
        authorImageUrl: String? = null
    ) = CommunicationArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = type,
            notificationId = notificationId,
            courseId = 3,
            creationDate = Clock.System.now(),
            category = NotificationCategory.COMMUNICATION,
            parameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                postMarkdownContent = "text",
                channelName = channelName,
                channelType = channelType,
                postId = postId,
                authorId = 6L,
                authorName = "Other Person",
                authorImageUrl = authorImageUrl,
                channelId = channelId,
                postAuthorName = "Other Person",
                replyMarkdownContent = if (replyId != null) "text" else null,
                replyAuthorName = "Other Person",
                replyAuthorId = 6L,
                replyImageUrl = authorImageUrl,
                replyId = replyId,
                channelModerator = "Other Person"
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )
}
