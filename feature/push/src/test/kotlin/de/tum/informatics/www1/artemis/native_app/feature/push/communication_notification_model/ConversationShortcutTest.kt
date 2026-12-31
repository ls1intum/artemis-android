package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.InitialsIcon
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.SHARE_CONVERSATION_CATEGORY
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.accountScope
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushSessionEndCleanup
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.util.Collections
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Notifications of conversations are posted as Android conversations, backed by a long-lived shortcut per conversation.
 * Course 3, conversation 11.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationShortcutTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private var cachedAccount: Account? = Account(id = 5L, name = "Markus Paulsen", username = "ge12abc")

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } answers { cachedAccount }
    }

    private val publisher = FakeShortcutPublisher()

    private val sessions = TestSessionGate(
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        serverUrl = "https://artemis.example.com/",
        cleanups = listOf(
            PushSessionEndCleanup(
                context = context,
                pushNotificationJobService = mockk(relaxed = true),
                pushNotificationConfigurationService = mockk(relaxed = true) { every { firebaseToken } returns flowOf(null) },
                pushTokenJournal = mockk(relaxed = true),
                dbProvider = databaseProvider,
                shortcutPublisher = publisher,
                imageFiles = mockk(relaxed = true),
                pdfPreviews = mockk(relaxed = true)
            )
        )
    )

    /**
     * The session the notifications are received for.
     */
    private val token: SessionToken = runBlocking { sessions.login("ge12abc") }.token

    private val artemisImageProvider: ArtemisImageProvider = mockk {
        coEvery { loadArtemisImage(any(), any()) } returns mockk<ErrorResult>(relaxed = true)
    }

    private val manager = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService,
        sessionGate = sessions.gate,
        shortcutPublisher = publisher,
        notificationImages = NotificationImages { _, _ -> null },
        imageFiles = mockk(relaxed = true),
        pdfPreviews = mockk(relaxed = true)
    )

    private val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11)

    private val conversationShortcutId = "conversation-38a96fd467312ec9-3-11"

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
    fun `the account scope hides the account and the server`() {
        assertEquals("38a96fd467312ec9", accountScope(SessionToken("https://artemis.example.com/", "ge12abc", 1)))
        // Only the host identifies the server, and a later login of the same account has the same scope.
        assertEquals("38a96fd467312ec9", accountScope(SessionToken("https://artemis.example.com", "ge12abc", 2)))
        assertEquals("cb7eedeb8ca72716", accountScope(SessionToken("https://other.example.com/", "ge12abc", 1)))
    }

    @Test
    fun `a direct message is posted as a conversation`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )

        val stored = dao.getCommunication(conversation.kind, conversation.id)
        val posted = posted(stored)
        val shortcut = publisher.pushed.last()
        assertEquals(conversationShortcutId, shortcut.id)
        assertEquals(shortcut.id, posted.shortcutId)
        assertEquals(shortcut.id, posted.locusId?.id)
        assertEquals(Notification.CATEGORY_MESSAGE, posted.category)

        assertTrue(shortcut.isLongLived())
        assertEquals(listOf("Other Person"), shortcut.persons().map { it.name.toString() })
        // The notification and the shortcut are named after the other person, the course names the group.
        val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(posted)
        assertEquals("Other Person", style?.conversationTitle?.toString())
        assertEquals("Other Person", shortcut.shortLabel.toString())
        assertEquals("Other Person", shortcut.longLabel.toString())
        val intent = shortcut.intent
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(CommunicationDeeplinks.ToCourseCommunication.inAppLink(3, 11), intent.data.toString())
        assertEquals(NotificationTargetManager.MAIN_ACTIVITY_CLASS_NAME, intent.component?.className)
    }

    @Test
    fun `direct messages of a course are told apart by the other person`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )
        manager.popNotification(
            token,
            notification(
                StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                postId = 61,
                channelId = 12,
                channelType = "oneToOneChat",
                channelName = "Third Person",
                authorId = 7L,
                authorName = "Third Person"
            )
        )

        assertEquals(listOf("Other Person", "Third Person"), publisher.pushed.map { it.shortLabel.toString() })
        assertEquals(
            listOf("Other Person", "Third Person"),
            publisher.pushed.map { it.longLabel.toString() }
        )
    }

    @Test
    fun `a group chat is labelled as a group chat instead of its members`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "groupChat"))

        val shortcut = publisher.pushed.single()
        assertEquals("Group chat", shortcut.shortLabel.toString())
        assertEquals("Group chat", shortcut.longLabel.toString())
    }

    @Test
    fun `a failing shortcut does not drop the notification`() = runTest {
        listOf(IllegalArgumentException("rejected"), IllegalStateException("locked")).forEachIndexed { index, failure ->
            publisher.failure = failure
            manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51L + index, channelId = 11L + index))

            val posted = posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 11L + index))
            assertNull(posted.shortcutId)
            assertNull(posted.locusId)
            // Without shortcut, the large icon shows the kind of the conversation.
            assertNotNull(posted.getLargeIcon())
        }
    }

    @Test
    fun `a rejected shortcut does not drop the notification`() = runTest {
        publisher.accepts = false

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))

        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertNull(posted.shortcutId)
        assertNull(posted.locusId)
    }

    @Test
    fun `a thread reply keeps the labels of its direct message`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )
        manager.popNotification(token, threadReply())

        assertDirectMessageLabels(publisher.pushed.last())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a thread reply in a direct message keeps the initials of the other person`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )
        manager.popNotification(
            token,
            notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17, channelType = null, channelName = null)
        )

        val expected = ProfilePictureData.InitialsPlaceholder(6, "Other Person").backgroundColor.toArgb()
        assertEquals(listOf(expected, expected), publisher.pushed.map { it.iconColor() })
    }

    @Test
    fun `a thread reply keeps the labels of the shortcut when its conversation is not stored anymore`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )
        manager.deleteCommunication(conversation, dao.getCommunication(conversation.kind, conversation.id).notificationId)

        manager.popNotification(token, threadReply())

        // The shortcut is kept as it is, rebuilt from the reply it would lose the name and the icon of the person.
        assertEquals(1, publisher.pushed.size)
        assertDirectMessageLabels(publisher.pushed.single())
        // It stays a share target as well.
        assertEquals(setOf(SHARE_CONVERSATION_CATEGORY), publisher.pushed.single().categories)
        val thread = posted(dao.getCommunication(PushCommunicationKind.THREAD, 51))
        assertEquals(conversationShortcutId, thread.shortcutId)
        // The icon comes from the kept shortcut, no large icon built from the reply replaces it.
        assertNull(thread.getLargeIcon())
    }

    @Test
    fun `a thread reply without conversation and shortcut is labelled as its conversation`() = runTest {
        manager.popNotification(token, threadReply(channelName = "random"))

        val shortcut = publisher.pushed.single()
        assertEquals("random", shortcut.shortLabel.toString())
        assertEquals("random", shortcut.longLabel.toString())
    }

    @Test
    fun `conversations that accept messages are share targets`() = runTest {
        listOf("channel" to 11L, "groupChat" to 12L, "oneToOneChat" to 13L).forEach { (channelType, channelId) ->
            manager.popNotification(
                token,
                notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = channelId * 10, channelId = channelId, channelType = channelType)
            )

            assertEquals(setOf(SHARE_CONVERSATION_CATEGORY), publisher.pushed.last().categories)
        }
    }

    @Test
    fun `an announcement is no share target`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))

        assertNull(publisher.pushed.single().categories)
    }

    @Test
    fun `a thread reply takes the share target from its stored conversation`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        manager.popNotification(token, threadReply())

        assertEquals(setOf(SHARE_CONVERSATION_CATEGORY), publisher.pushed.last().categories)
    }

    @Test
    fun `a thread reply in an announcement is no share target`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))
        manager.popNotification(token, threadReply())

        assertEquals(2, publisher.pushed.size)
        assertNull(publisher.pushed.last().categories)
    }

    @Test
    fun `a thread reply without stored conversation is no share target`() = runTest {
        // The reply alone does not tell whether the conversation accepts new messages, e.g. an announcement.
        manager.popNotification(token, threadReply(channelName = "random"))

        assertNull(publisher.pushed.single().categories)
    }

    private fun assertDirectMessageLabels(shortcut: ShortcutInfoCompat) {
        assertEquals(conversationShortcutId, shortcut.id)
        assertEquals("Other Person", shortcut.shortLabel.toString())
        assertEquals("Other Person", shortcut.longLabel.toString())
    }

    /**
     * The payload of a reply carries no conversation type.
     */
    private fun threadReply(channelName: String? = null) = notification(
        ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION,
        postId = 51,
        replyId = 17,
        channelType = null,
        channelName = channelName,
        authorId = 7L,
        authorName = "Third Person"
    )

    @Test
    fun `group chats and course channels carry all known senders`() = runTest {
        listOf("groupChat" to 11L, "channel" to 12L).forEach { (channelType, channelId) ->
            manager.popNotification(
                token,
                notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = channelId * 10, channelId = channelId, channelType = channelType)
            )
            manager.popNotification(
                token,
                notification(
                    StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                    postId = channelId * 10 + 1,
                    channelId = channelId,
                    channelType = channelType,
                    authorId = 7L,
                    authorName = "Third Person"
                )
            )

            assertEquals(
                listOf("Other Person", "Third Person"),
                publisher.pushed.last().persons().map { it.name.toString() }
            )
        }
    }

    @Test
    fun `mentions and chats are conversations too`() = runTest {
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 51))
        assertConversation(posted(dao.getCommunication(conversation.kind, conversation.id)), conversationShortcutId)

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 60, channelId = 12))
        assertConversation(
            posted(dao.getCommunication(PushCommunicationKind.CONVERSATION, 12)),
            "conversation-38a96fd467312ec9-3-12"
        )
    }

    @Test
    fun `a thread notification uses the shortcut of its conversation`() = runTest {
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52))

        val thread = posted(dao.getCommunication(PushCommunicationKind.THREAD, 51))
        val post = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertConversation(thread, conversationShortcutId)
        assertConversation(post, conversationShortcutId)
        // The shortcut stands for the conversation, the thread does not rename it.
        assertEquals(publisher.pushed.first().shortLabel.toString(), publisher.pushed.last().shortLabel.toString())
    }

    @Test
    fun `an announcement is a conversation`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))

        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertConversation(posted, conversationShortcutId)
        val shortcut = publisher.pushed.single()
        assertEquals("Announcement", shortcut.shortLabel.toString())
        // Every message of an announcement shows its sender and avatar.
        assertTrue(NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(posted)?.isGroupConversation == true)
    }

    @Test
    fun `channel management is no conversation`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, postId = null, notificationId = 90))

        val shown = activeNotifications()
        assertEquals(1, shown.size)
        assertNull(shown.single().notification.shortcutId)
        assertNull(shown.single().notification.category)
        assertEquals(emptyList(), publisher.pushed)
    }

    @Test
    fun `removed from channel and channel deleted remove the shortcut`() = runTest {
        listOf(
            StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION,
            StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION
        ).forEachIndexed { index, type ->
            manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51L + index))
            val post = dao.getCommunication(conversation.kind, conversation.id)
            publisher.onRemove = {
                // Whatever the conversation showed is gone before its shortcut is removed.
                assertNull(runBlocking { dao.findCommunication(conversation.kind, conversation.id) })
                assertTrue(activeNotifications().none { it.id == post.notificationId })
            }

            manager.popNotification(token, notification(type, postId = null, notificationId = 90L + index))

            assertEquals(listOf(conversationShortcutId), publisher.removed.single())
            publisher.removed.clear()
        }
    }

    @Test
    fun `a removal is not undone by an in-flight notification`() = runBlocking {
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
        try {
            withTimeout(5_000) { loading.await() }
            withTimeout(5_000) {
                manager.popNotification(
                    token,
                    notification(StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION, postId = null, notificationId = 90)
                )
            }
        } finally {
            release.complete(Unit)
            withTimeout(5_000) { pop.join() }
        }

        assertNull(dao.findCommunication(conversation.kind, conversation.id))
        // Only the removal itself is shown.
        val shown = activeNotifications().single()
        assertNull(shown.notification.shortcutId)
        assertEquals(emptyList(), publisher.pushed)
        assertEquals(listOf(listOf(conversationShortcutId)), publisher.removed)
    }

    @Test
    fun `the shortcut is published without a cached account`() = runTest {
        // The scope comes with the login, the account is only known once it was loaded.
        cachedAccount = null

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))

        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertEquals(conversationShortcutId, posted.shortcutId)
        assertEquals(listOf(conversationShortcutId), publisher.pushed.map { it.id })
    }

    @Test
    fun `dismissing a notification keeps the shortcut`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        val stored = dao.getCommunication(conversation.kind, conversation.id)

        manager.deleteCommunication(conversation, stored.notificationId)

        assertEquals(emptyList(), activeNotifications())
        assertEquals(emptyList(), publisher.removed)
        assertEquals(setOf(conversationShortcutId), publisher.stored)
    }

    @Test
    fun `the end of the session removes the shortcuts of all conversations`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 61, channelId = 12))
        assertEquals(setOf(conversationShortcutId, "conversation-38a96fd467312ec9-3-12"), publisher.stored)

        sessions.logout()

        assertEquals(emptySet(), publisher.stored)
    }

    @Test
    fun `a removal of the shortcuts that failed is repeated before the next login`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))
        publisher.removalFailures = 1

        sessions.logout()
        sessions.login("ab34cde")

        assertEquals(emptySet(), publisher.stored)
    }

    @Test
    fun `a notification that is built while the session ends publishes no shortcut`() = runBlocking {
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
        try {
            withTimeout(5_000) { loading.await() }
            withTimeout(5_000) { sessions.logout() }
        } finally {
            release.complete(Unit)
            withTimeout(5_000) { pop.join() }
        }

        assertEquals(emptyList(), publisher.pushed)
        assertEquals(emptyList(), activeNotifications())
    }

    @Test
    fun `the lock screen version names the sender and the conversation without the message`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))

        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, posted.visibility)
        assertPublicVersion(posted, "New message from Other Person: random")
    }

    @Test
    fun `the lock screen version of a direct message names it as such`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "oneToOneChat", channelName = "Other Person")
        )

        assertPublicVersion(posted(dao.getCommunication(conversation.kind, conversation.id)), "New message from Other Person: Direct message")
    }

    @Test
    fun `the lock screen version of an announcement names its sender`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))

        assertPublicVersion(posted(dao.getCommunication(conversation.kind, conversation.id)), "New announcement from Other Person")
    }

    @Test
    fun `the lock screen version of a thread names the thread`() = runTest {
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))

        assertPublicVersion(posted(dao.getCommunication(PushCommunicationKind.THREAD, 51)), "New message from Other Person: Re: random")
    }

    @Test
    fun `the lock screen version of a hint names only the conversation`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, postId = null, notificationId = 90))

        assertPublicVersion(activeNotifications().single().notification, "random")
    }

    @Test
    fun `the lock screen version of a channel without name does not name the course`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelName = null))

        val posted = posted(dao.getCommunication(conversation.kind, conversation.id))
        // The notification itself names the course instead.
        assertEquals("Test Course", NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(posted)?.conversationTitle?.toString())
        assertPublicVersion(posted, "New message from Other Person: Conversation")
    }

    @Test
    fun `the lock screen version of a group chat names it as such`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, channelType = "groupChat", channelName = null)
        )

        assertPublicVersion(posted(dao.getCommunication(conversation.kind, conversation.id)), "New message from Other Person: Group chat")
    }

    @Test
    fun `the lock screen version of the summary does not name the course`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51))

        val summary = context.getSystemService(NotificationManager::class.java).activeNotifications
            .single { it.tag != null }.notification
        assertEquals(NotificationCompat.VISIBILITY_PRIVATE, summary.visibility)
        val public = assertNotNull(summary.publicVersion)
        assertEquals("Artemis", public.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertNull(public.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
    }

    /**
     * The public version shows [title] and nothing of the message: no text, no image, no actions.
     */
    private fun assertPublicVersion(notification: Notification, title: String) {
        val public = assertNotNull(notification.publicVersion)
        assertEquals(title, public.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertNull(public.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertNull(public.extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
        assertNull(public.extras.getParcelableArray(Notification.EXTRA_MESSAGES))
        assertNull(public.getLargeIcon())
        assertEquals(0, public.actions?.size ?: 0)
    }

    private fun assertConversation(notification: Notification, shortcutId: String) {
        assertEquals(shortcutId, notification.shortcutId)
        assertEquals(shortcutId, notification.locusId?.id)
        assertEquals(Notification.CATEGORY_MESSAGE, notification.category)
        assertNotEquals(0, publisher.pushed.count { it.id == shortcutId })
    }

    /**
     * The notifications of the communications, without the summaries of their courses.
     */
    private fun activeNotifications(): List<StatusBarNotification> =
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.tag == null }

    private fun posted(communication: PushCommunicationEntity): Notification =
        assertNotNull(activeNotifications().singleOrNull { it.id == communication.notificationId }).notification

    /**
     * ShortcutInfoCompat has no public getters for these, the system reads them when the shortcut is published.
     */
    private fun ShortcutInfoCompat.isLongLived(): Boolean =
        ShortcutInfoCompat::class.java.getDeclaredField("mIsLongLived").apply { isAccessible = true }.getBoolean(this)

    private fun ShortcutInfoCompat.persons(): List<Person> {
        val field = ShortcutInfoCompat::class.java.getDeclaredField("mPersons").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val persons = field.get(this) as Array<Person>?
        return persons.orEmpty().toList()
    }

    /**
     * The color of the circle of an initials icon, at the top of the icon, above the initials.
     */
    private fun ShortcutInfoCompat.iconColor(): Int {
        val icon = ShortcutInfoCompat::class.java.getDeclaredField("mIcon").apply { isAccessible = true }.get(this) as IconCompat
        val size = InitialsIcon.SIZE_PX
        return assertNotNull(icon.loadDrawable(context)).toBitmap(size, size).getPixel(size / 2, size / 10)
    }

    private class FakeShortcutPublisher : ShortcutPublisher {
        val pushed: MutableList<ShortcutInfoCompat> = Collections.synchronizedList(mutableListOf())
        val removed: MutableList<List<String>> = Collections.synchronizedList(mutableListOf())

        /**
         * The ids of the shortcuts that the system keeps.
         */
        val stored: MutableSet<String> = Collections.synchronizedSet(mutableSetOf())

        /**
         * The number of the next removals of all shortcuts that the system rejects.
         */
        @Volatile
        var removalFailures = 0
        var onRemove: () -> Unit = {}
        var failure: RuntimeException? = null
        var accepts = true

        override fun push(shortcut: ShortcutInfoCompat): Boolean {
            failure?.let { throw it }
            if (accepts) {
                pushed += shortcut
                stored += shortcut.id
            }
            return accepts
        }

        override fun find(id: String): ShortcutInfoCompat? = pushed.lastOrNull { it.id == id }

        override fun remove(ids: List<String>) {
            onRemove()
            removed += ids
            stored -= ids.toSet()
        }

        override fun removeWithPrefix(prefix: String) {
            if (removalFailures > 0) {
                removalFailures--
                throw IllegalStateException("The user is locked")
            }
            synchronized(stored) { stored.removeAll { id -> id.startsWith(prefix) } }
        }
    }

    private fun notification(
        type: CommunicationNotificationType,
        postId: Long?,
        replyId: Long? = null,
        channelId: Long = 11,
        notificationId: Long = postId ?: 1,
        channelType: String? = "channel",
        channelName: String? = "random",
        authorId: Long = 6L,
        authorName: String = "Other Person",
        authorImageUrl: String? = null
    ) = CommunicationArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = type,
            notificationId = notificationId,
            courseId = 3,
            creationDate = Clock.System.now(),
            category = NotificationCategory.COMMUNICATION,
            flatParameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                postMarkdownContent = "text",
                channelName = channelName,
                channelType = channelType,
                postId = postId,
                authorId = authorId,
                authorName = authorName,
                authorImageUrl = authorImageUrl,
                channelId = channelId,
                postAuthorName = authorName,
                replyMarkdownContent = if (replyId != null) "text" else null,
                replyAuthorName = authorName,
                replyAuthorId = authorId,
                replyImageUrl = authorImageUrl,
                replyId = replyId,
                channelModerator = "Other Person"
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )
}
