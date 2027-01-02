package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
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
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationText
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushSessionEndCleanup
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import io.mockk.verify
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode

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

    /**
     * The previews of the manager with images, which the end of the session ends.
     */
    private var endedPreviews: NotificationPdfPreviews? = null

    private val sessions = TestSessionGate(
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
        cleanups = listOf(
            PushSessionEndCleanup(
                context = context,
                pushNotificationJobService = mockk(relaxed = true),
                pushNotificationConfigurationService = mockk(relaxed = true) { every { firebaseToken } returns flowOf(null) },
                pushTokenJournal = mockk(relaxed = true),
                dbProvider = databaseProvider,
                shortcutPublisher = mockk(relaxed = true),
                imageFiles = NotificationImageFiles(imageFolder()),
                pdfPreviews = mockk { every { deleteAll() } answers { endedPreviews?.deleteAll() } }
            )
        )
    )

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
        },
        notificationImages = NotificationImages { _, _ -> null },
        imageFiles = mockk(relaxed = true),
        pdfPreviews = mockk(relaxed = true)
    )

    private val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11)
    private val thread = PushCommunicationKey(PushCommunicationKind.THREAD, 51)

    /**
     * The summaries remember recent posts and cancels for a few seconds, not across tests.
     */
    @Before
    fun forgetRecentGroupChanges() = CommunicationNotificationSummary.forgetAll()

    @After
    fun tearDown() {
        databaseProvider.database.close()
    }

    /**
     * FileProvider keeps the folders of its first use for the whole process, Robolectric gives every test its own cache
     * folder.
     */
    @Before
    fun forgetFileProviderFolders() {
        val cache = FileProvider::class.java.getDeclaredField("sCache").apply { isAccessible = true }.get(null) as HashMap<*, *>
        synchronized(cache) { cache.clear() }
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
    @Test
    fun `the first image of a message is found`() {
        val markwon = CommunicationNotificationText.createPlainTextMarkwon(context)
        assertEquals(
            "/api/core/files/markdown/a.png",
            CommunicationNotificationText.firstImagePath("Look ![a](/api/core/files/markdown/a.png) and ![b](/b.png)", markwon)
        )
        assertNull(CommunicationNotificationText.firstImagePath("No image, only a [link](/api/core/files/a.png)", markwon))
        // The description of the shown image is left out, also of an image that is no uploaded file.
        assertEquals(
            "Look b",
            CommunicationNotificationText.toPlainText(
                "![a](/api/core/files/markdown/a.png) Look ![b](/api/core/files/markdown/b.png)",
                markwon,
                shownImagePath = "/api/core/files/markdown/a.png"
            )
        )
        assertEquals("Look", CommunicationNotificationText.toPlainText("Look ![a](/api/core/files/a%20b.png)", markwon, "/api/core/files/a%20b.png"))
        assertEquals("Look a", CommunicationNotificationText.toPlainText("Look ![a](/api/core/files/markdown/a.png)", markwon))
        // No text is lost where the file pattern of uploads takes in more than the shown image.
        assertTrue(
            CommunicationNotificationText.toPlainText(
                "![a](/api/core/files/a%20b.png) Keep this text ![b](/api/core/files/b.png)",
                markwon,
                "/api/core/files/a%20b.png"
            ).contains("Keep this text")
        )
        // An image in code or an escaped one is text, the shown image is the one that follows.
        assertEquals(
            "![a](/api/core/files/b.png) Keep this text",
            CommunicationNotificationText.toPlainText(
                "`![a](/api/core/files/b.png)` Keep this text ![b](/api/core/files/b.png)",
                markwon,
                "/api/core/files/b.png"
            )
        )
        assertEquals(
            "!a Keep this text",
            CommunicationNotificationText.toPlainText(
                "\\![a](/api/core/files/b.png) Keep this text ![b](/api/core/files/b.png)",
                markwon,
                "/api/core/files/b.png"
            )
        )
        // Characters of the private use area are text like any other.
        assertEquals(
            "\uE000999\uE001 Look",
            CommunicationNotificationText.toPlainText("\uE000999\uE001 Look ![a](/api/core/files/a.png)", markwon, "/api/core/files/a.png")
        )
    }

    @Test
    fun `the first pdf of a message is found`() {
        val markwon = CommunicationNotificationText.createPlainTextMarkwon(context)
        assertEquals("/api/core/files/attachments/a.pdf", CommunicationNotificationText.firstPdfPath("See [a.pdf](/api/core/files/attachments/a.pdf)", markwon))
        // The first link to a pdf of the files, whatever the case of its extension and with a query or fragment.
        assertEquals(
            "/api/core/files/b.PDF?download=1#page=2",
            CommunicationNotificationText.firstPdfPath(
                "[x.txt](/api/core/files/x.txt) [b.pdf](/api/core/files/b.PDF?download=1#page=2) [c.pdf](/api/core/files/c.pdf)",
                markwon
            )
        )
        listOf(
            // An image, a pdf of another site, a file that is no pdf, a pdf only by its query, a link in code.
            "![a](/api/core/files/a.pdf)",
            "[a.pdf](https://example.com/api/core/files/a.pdf)",
            "[a.pdf](/api/core/files/a.png)",
            "[a.pdf](/api/core/files/a?name=a.pdf)",
            "`[a.pdf](/api/core/files/a.pdf)`",
            "[a.pdf](/api/core/courses/a.pdf)",
            "No pdf"
        ).forEach { markdown ->
            assertNull(CommunicationNotificationText.firstPdfPath(markdown, markwon), markdown)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the first page of a pdf is shown in the notification with the text as caption`() = runTest {
        val previews = FakePdfPreviews { _, _, output -> writePreview(output) }
        val manager = managerWithImages(pdfPreviews = previews) { error("no image to load") }

        manager.popNotification(
            token,
            notification(
                StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                postId = 51,
                text = "Slides [week1.pdf](/api/core/files/attachments/week1.pdf)"
            )
        )

        val (message, caption) = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages
        assertEquals(listOf("/api/core/files/attachments/week1.pdf"), previews.rendered)
        assertEquals("PDF", message.text.toString())
        assertEquals("image/jpeg", message.dataMimeType)
        val file = assertNotNull(imageFile(message))
        assertTrue(file.isFile)
        assertEquals("jpg", file.extension)
        // The name of the file is part of the caption, as the message shows it.
        assertEquals("Slides week1.pdf", caption.text.toString())
        assertNull(caption.dataUri)
        // The partial file of the render was published, none is left.
        assertEquals(listOf(file), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an image is preferred over a pdf of the same message`() = runTest {
        val previews = FakePdfPreviews { _, _, output -> writePreview(output) }
        val manager = managerWithImages(pdfPreviews = previews) { bitmap() }

        manager.popNotification(
            token,
            notification(
                StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
                postId = 51,
                text = "[b.pdf](/api/core/files/b.pdf) ![a](/api/core/files/markdown/a.png)"
            )
        )

        val message = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.first()
        assertEquals("Image", message.text.toString())
        assertEquals(emptyList(), previews.rendered)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a newer pdf is shown instead of an older image`() = runTest {
        val requested = mutableListOf<String>()
        val previews = FakePdfPreviews { _, _, output -> writePreview(output) }
        val manager = managerWithImages(pdfPreviews = previews) { path -> requested += path; bitmap() }

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "![a](/api/core/files/markdown/a.png)")
        )
        requested.clear()
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52, text = "[b.pdf](/api/core/files/b.pdf)")
        )

        val messages = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages
        assertEquals(listOf("/api/core/files/b.pdf"), previews.rendered)
        assertEquals(emptyList(), requested)
        // Only the newer message shows its file, the older one shows its text.
        assertEquals(listOf("a", "PDF", "b.pdf"), messages.map { it.text.toString() })
        assertEquals(listOf(false, true, false), messages.map { it.dataUri != null })
    }

    @Test
    fun `a pdf whose preview fails shows the text only and leaves no file`() = runTest {
        val previews = FakePdfPreviews { _, _, output ->
            // A worker that wrote part of its preview before it failed.
            output.parentFile?.mkdirs()
            output.writeBytes(byteArrayOf(1, 2, 3))
            false
        }
        val manager = managerWithImages(pdfPreviews = previews) { null }

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "Slides [week1.pdf](/api/core/files/week1.pdf)")
        )

        val message = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.single()
        assertNull(message.dataUri)
        assertEquals("Slides week1.pdf", message.text.toString())
        assertEquals(emptyList(), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a preview that completes after the logout is not published`() = runBlocking {
        val renderStarted = CompletableDeferred<Unit>()
        val finishRender = CompletableDeferred<Unit>()
        val previews = FakePdfPreviews { _, _, output ->
            renderStarted.complete(Unit)
            finishRender.await()
            writePreview(output)
        }
        val manager = managerWithImages(pdfPreviews = previews) { null }
        val build = launch(Dispatchers.IO) {
            manager.popNotification(
                token,
                notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "[a.pdf](/api/core/files/a.pdf)")
            )
        }
        withTimeout(5_000) { renderStarted.await() }

        sessions.logout()
        finishRender.complete(Unit)
        build.join()

        // The renders of the session were ended with it.
        assertEquals(1, previews.deletions)
        assertEquals(emptyList(), activeNotifications())
        assertEquals(emptyList(), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a preview whose notification was deleted while it rendered is not published`() = runBlocking {
        val imageFiles = spyk(NotificationImageFiles(imageFolder()))
        val render = BlockedRender()
        val manager = managerWithImages(pdfPreviews = render.previews, imageFiles = imageFiles) { null }
        val build = launch(Dispatchers.IO) {
            manager.popNotification(
                token,
                notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "[a.pdf](/api/core/files/a.pdf)")
            )
        }
        withTimeout(5_000) { render.started.await() }

        val communication = dao.getCommunication(conversation.kind, conversation.id)
        manager.deleteCommunication(communication.key, communication.notificationId)
        render.finish.complete(Unit)
        build.join()

        // The preview was rendered completely, it is discarded only because the notification is gone.
        assertTrue(render.writtenBytes > 0L)
        verify(exactly = 0) { imageFiles.publish(any()) }
        assertEquals(emptyList(), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a preview is not published if another account signed in while it rendered`() = runBlocking {
        val imageFiles = spyk(NotificationImageFiles(imageFolder()))
        val render = BlockedRender()
        val manager = managerWithImages(pdfPreviews = render.previews, imageFiles = imageFiles) { null }
        val build = launch(Dispatchers.IO) {
            manager.popNotification(
                token,
                notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "[a.pdf](/api/core/files/a.pdf)")
            )
        }
        withTimeout(5_000) { render.started.await() }

        sessions.login("ge34xyz")
        render.finish.complete(Unit)
        build.join()

        assertTrue(render.writtenBytes > 0L)
        verify(exactly = 0) { imageFiles.publish(any()) }
        assertEquals(emptyList(), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the image of a message is shown in the notification`() = runTest {
        val requested = mutableListOf<String>()
        val manager = managerWithImages { path -> requested += path; bitmap() }

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "Look ![screenshot](/api/core/files/markdown/a.png)")
        )

        // The system shows only the image of a message with one, so its text follows as a message of its own.
        val (message, caption) = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages
        assertEquals(listOf("/api/core/files/markdown/a.png"), requested)
        assertEquals("image/jpeg", message.dataMimeType)
        assertTrue(assertNotNull(imageFile(message)).isFile)
        assertEquals("Image", message.text.toString())
        assertEquals("Look", caption.text.toString())
        assertNull(caption.dataUri)
        assertEquals(message.person?.name, caption.person?.name)
        assertEquals(message.timestamp, caption.timestamp)
        // Not on the lock screen.
        assertNull(posted(dao.getCommunication(conversation.kind, conversation.id)).publicVersion?.extras?.getParcelableArray(Notification.EXTRA_MESSAGES))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a message of only an image has a text`() = runTest {
        val manager = managerWithImages { bitmap() }

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "![](/api/core/files/markdown/a.png)")
        )

        val message = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.single()
        assertEquals("Image", message.text.toString())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an image with a caption is kept when the system keeps only the latest messages`() = runTest {
        val manager = managerWithImages { bitmap() }

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 1, text = "Look ![a](/api/core/files/markdown/a.png)")
        )
        (2L..25L).forEach { postId ->
            manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = postId, text = "Text $postId"))
        }
        val full = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages
        // 25 messages with the image and its caption would be 26 entries. The oldest message, here the one with the
        // image, has no room for both and shows its text only.
        assertEquals(25, full.size)
        assertNull(full.firstOrNull { it.dataUri != null })
        assertEquals("Look a", full.first().text.toString())
        // Its image file is not kept either.
        assertEquals(emptyList(), imageFolder().walk().filter { it.isFile }.toList())

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 26, text = "See ![b](/api/core/files/markdown/b.png)")
        )
        val messages = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages
        assertEquals(25, messages.size)
        assertEquals("image/jpeg", messages[23].dataMimeType)
        assertEquals("See", messages[24].text.toString())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an image whose post fails is shown by the next build`() = runTest {
        var pushes = 0
        // The shortcut is published before each post. The first post, without the image, succeeds, the one with it fails.
        val manager = managerWithImages(
            pushShortcut = {
                pushes += 1
                if (pushes == 2) throw SecurityException("The shortcut was rejected")
                true
            }
        ) { bitmap() }

        manager.popNotification(token, imagePost(postId = 51))
        assertEquals(2, pushes)
        assertNull(shownImage())

        manager.repopNotification(token, conversation)
        assertEquals(listOf(assertNotNull(shownImage())), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the notification is posted with its alert before its image is loaded and updated without one`() = runBlocking {
        val load = BlockedLoad()
        val manager = managerWithImages(load = load::load)
        val push = launch(Dispatchers.IO) { manager.popNotification(token, imagePost(postId = 51)) }
        withTimeout(5_000) { load.started.await() }

        val first = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertEquals("a", messagingStyle(first).messages.single().text.toString())
        assertFalse(isSilent(first))

        load.finish.complete(Unit)
        push.join()
        assertNotNull(shownImage())
        assertTrue(isSilent(posted(dao.getCommunication(conversation.kind, conversation.id))))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a slow image holds up the push only for a while and is added later`() = runBlocking {
        val load = BlockedLoad()
        val manager = managerWithImages(imageWait = 50.milliseconds, load = load::load)

        withTimeout(5_000) { manager.popNotification(token, imagePost(postId = 51)) }
        assertNull(shownImage())

        load.finish.complete(Unit)
        withTimeout(5_000) { while (shownImage() == null) delay(20) }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `later messages show the loaded image again without loading it`() = runTest {
        var loads = 0
        val manager = managerWithImages { loads += 1; bitmap() }

        manager.popNotification(token, imagePost(postId = 51))
        val file = assertNotNull(shownImage())
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52, text = "Text"))
        manager.repopNotification(token, conversation)

        assertEquals(1, loads)
        assertEquals(file, shownImage())
        assertTrue(file.isFile)
        assertEquals(listOf(file), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a message that arrives while an image is loaded is shown right away and the image is loaded once`() = runBlocking {
        val load = BlockedLoad()
        val manager = managerWithImages(load = load::load)
        val push = launch(Dispatchers.IO) { manager.popNotification(token, imagePost(postId = 51)) }
        withTimeout(5_000) { load.started.await() }

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52, text = "Text"))
        val second = posted(dao.getCommunication(conversation.kind, conversation.id))
        assertEquals(listOf("a", "Text"), messagingStyle(second).messages.map { it.text.toString() })
        assertFalse(isSilent(second))

        load.finish.complete(Unit)
        push.join()
        assertEquals(1, load.count)
        assertNotNull(shownImage())
        assertEquals("Text", messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.last().text.toString())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a notification that is deleted while its image is loaded does not come back`() = runBlocking {
        val load = BlockedLoad()
        val manager = managerWithImages(load = load::load)
        val push = launch(Dispatchers.IO) { manager.popNotification(token, imagePost(postId = 51)) }
        withTimeout(5_000) { load.started.await() }

        manager.deleteCommunication(conversation)
        load.finish.complete(Unit)
        push.join()

        assertEquals(emptyList(), activeNotifications())
        assertEquals(emptyList(), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an image that failed to load is loaded again by the next build`() = runTest {
        var loads = 0
        val manager = managerWithImages { loads += 1; if (loads == 1) error("The load failed") else bitmap() }

        manager.popNotification(token, imagePost(postId = 51))
        assertNull(shownImage())

        manager.repopNotification(token, conversation)
        assertEquals(2, loads)
        assertNotNull(shownImage())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a dismissed notification does not come back before its dismissal is reported`() = runBlocking {
        val load = BlockedLoad()
        val manager = managerWithImages(load = load::load)
        val push = launch(Dispatchers.IO) { manager.popNotification(token, imagePost(postId = 51)) }
        withTimeout(5_000) { load.started.await() }

        // The system removed the notification, its delete intent is still on its way: the messages are stored.
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        context.getSystemService(NotificationManager::class.java).cancel(stored.notificationId)
        load.finish.complete(Unit)
        push.join()

        assertEquals(emptyList(), activeNotifications())
        assertEquals(emptyList(), imageFolder().walk().filter { it.isFile }.toList())
    }

    @Test
    fun `a message whose image cannot be loaded shows its text only`() = runTest {
        val manager = managerWithImages { null }

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "Look ![screenshot](https://example.com/a.png)")
        )

        val message = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.single()
        assertNull(message.dataUri)
        assertEquals("Look screenshot", message.text.toString())
    }

    @Test
    fun `a message of only an image that cannot be loaded has a text`() = runTest {
        val manager = managerWithImages { null }

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "![](/api/core/files/markdown/a.png)")
        )

        val message = messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.single()
        assertNull(message.dataUri)
        assertEquals("Image", message.text.toString())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a load that is cancelled while it writes its image leaves no file`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        var isWritten = false
        val imageFiles = spyk(NotificationImageFiles(imageFolder()))
        // The cancellation discards the result of the commit that wrote the file.
        every { imageFiles.write(any(), any()) } answers {
            callOriginal().also { file ->
                isWritten = file?.isFile == true
                scope.cancel()
            }
        }
        val manager = managerWithImages(imageFiles = imageFiles, scope = scope) { bitmap() }
        manager.popNotification(token, imagePost(postId = 51))

        assertTrue(isWritten)
        assertEquals(emptyList(), imageFolder().walkTopDown().filter { it.isFile }.toList())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `an image that is loaded when the session ends is not written`() = runBlocking {
        val loadStarted = CompletableDeferred<Unit>()
        val finishLoad = CompletableDeferred<Unit>()
        val imageFiles = spyk(NotificationImageFiles(imageFolder()))
        val manager = managerWithImages(imageFiles = imageFiles) {
            loadStarted.complete(Unit)
            finishLoad.await()
            bitmap()
        }
        val build = launch(Dispatchers.IO) {
            manager.popNotification(
                token,
                notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "![a](/api/core/files/markdown/a.png)")
            )
        }
        withTimeout(5_000) { loadStarted.await() }

        // Another login of the same account is another session.
        sessions.logout()
        sessions.login()
        finishLoad.complete(Unit)
        build.join()

        verify(exactly = 0) { imageFiles.write(any(), any()) }
        assertEquals(emptyList(), activeNotifications())
        assertFalse(imageFolder().exists())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `the image file is deleted with its notification and with the session`() = runTest {
        val manager = managerWithImages { bitmap() }
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 51, text = "![a](/api/core/files/markdown/a.png)")
        )
        val first = assertNotNull(imageFile(messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.first()))

        manager.deleteCommunication(conversation)
        assertFalse(first.exists())

        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = 52, text = "![a](/api/core/files/markdown/a.png)")
        )
        val second = assertNotNull(imageFile(messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.first()))

        sessions.logout()
        assertFalse(second.exists())
    }

    /**
     * A load of an image that waits until the test lets it finish.
     */
    private inner class BlockedLoad {
        val started = CompletableDeferred<Unit>()

        val finish = CompletableDeferred<Unit>()

        @Volatile
        var count = 0

        suspend fun load(@Suppress("UNUSED_PARAMETER") path: String): Bitmap {
            count += 1
            started.complete(Unit)
            finish.await()
            return bitmap()
        }
    }

    private fun imagePost(postId: Long) =
        notification(StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION, postId = postId, text = "![a](/api/core/files/markdown/a.png)")

    private suspend fun shownImage(): File? =
        messagingStyle(posted(dao.getCommunication(conversation.kind, conversation.id))).messages.firstNotNullOfOrNull(::imageFile)

    private fun isSilent(notification: Notification): Boolean =
        notification.groupAlertBehavior == Notification.GROUP_ALERT_SUMMARY

    /**
     * Renders like the worker would, see [NotificationPdfPreviews].
     */
    private class FakePdfPreviews(private val renderInto: suspend (SessionToken, String, File) -> Boolean) : NotificationPdfPreviews {
        val rendered = mutableListOf<String>()

        var deletions = 0

        override suspend fun render(token: SessionToken, path: String, output: File): Boolean {
            rendered += path
            return renderInto(token, path, output)
        }

        override fun deleteAll() {
            deletions++
        }
    }

    /**
     * A render that waits until the test lets it finish, and then writes a complete preview.
     */
    private inner class BlockedRender {
        val started = CompletableDeferred<Unit>()

        val finish = CompletableDeferred<Unit>()

        @Volatile
        var writtenBytes = 0L

        val previews = FakePdfPreviews { _, _, output ->
            started.complete(Unit)
            finish.await()
            writePreview(output)
            writtenBytes = output.length()
            true
        }
    }

    private fun writePreview(output: File): Boolean {
        // The end of the session deletes the folder, the worker still holds its descriptor of the partial file.
        output.parentFile?.mkdirs()
        output.outputStream().use { stream -> bitmap().compress(Bitmap.CompressFormat.JPEG, 85, stream) }
        return true
    }

    private fun managerWithImages(
        pdfPreviews: NotificationPdfPreviews = FakePdfPreviews { _, _, _ -> false },
        imageFiles: NotificationImageFiles = NotificationImageFiles(imageFolder()),
        pushShortcut: () -> Boolean = { true },
        scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        // Long enough for a slow machine, so that the image is shown once the push is handled.
        imageWait: Duration = 30.seconds,
        load: suspend (String) -> Bitmap?
    ) = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService,
        sessionGate = sessions.gate,
        shortcutPublisher = mockk(relaxed = true) {
            every { push(any()) } answers { pushShortcut() }
            every { find(any()) } returns null
        },
        notificationImages = NotificationImages { _, path -> load(path) },
        imageFiles = imageFiles,
        pdfPreviews = pdfPreviews,
        scope = scope,
        imageWait = imageWait
    ).also { endedPreviews = pdfPreviews }

    private fun bitmap(): Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    private fun imageFolder() = File(context.cacheDir, NotificationImageFiles.FOLDER)

    /**
     * The file behind the content uri of the file provider of the app, whose path "cache" is the cache folder.
     */
    private fun imageFile(message: NotificationCompat.MessagingStyle.Message): File? {
        val uri = message.dataUri ?: return null
        assertEquals("${context.packageName}.fileprovider", uri.authority)
        val relative = uri.path.orEmpty().removePrefix("/cache/")
        return File(context.cacheDir, relative)
    }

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
        flatParameters = CourseNotificationParameters(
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
