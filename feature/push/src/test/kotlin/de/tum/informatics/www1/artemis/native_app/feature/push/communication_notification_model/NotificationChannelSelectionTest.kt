package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.ReplyReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImages
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.every
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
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
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Each push is posted in the notification channel of its priority class, silent updates keep the channel of the shown
 * notification. Course 3, conversation 11.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NotificationChannelSelectionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val account = Account(id = 5L, name = "Markus Paulsen", username = "ge12abc")

    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } returns account
    }

    private val artemisImageProvider: ArtemisImageProvider = mockk {
        coEvery { loadArtemisImage(any(), any()) } returns mockk<ErrorResult>(relaxed = true)
    }

    private val shortcutPublisher: ShortcutPublisher = mockk(relaxed = true) {
        every { push(any()) } returns true
        every { find(any()) } returns null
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
        shortcutPublisher = shortcutPublisher,
        notificationImages = NotificationImages { _, _ -> null },
        imageFiles = mockk(relaxed = true),
        pdfPreviews = mockk(relaxed = true)
    )

    private val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11)

    private val chat = ArtemisNotificationChannel.CommunicationNotificationChannel.id
    private val directMessage = ArtemisNotificationChannel.DirectMessageNotificationChannel.id
    private val mention = ArtemisNotificationChannel.MentionNotificationChannel.id
    private val announcement = ArtemisNotificationChannel.AnnouncementNotificationChannel.id
    private val misc = ArtemisNotificationChannel.MiscNotificationChannel.id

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
    fun `a post in a one-to-one chat uses the direct message channel`() = runTest {
        manager.popNotification(token, post(postId = 51, channelType = "oneToOneChat"))

        assertEquals(directMessage, postedChannel(conversation))
    }

    @Test
    fun `a post in a group chat uses the direct message channel`() = runTest {
        manager.popNotification(token, post(postId = 51, channelType = "groupChat"))

        assertEquals(directMessage, postedChannel(conversation))
    }

    @Test
    fun `a post in a course channel uses the chat channel`() = runTest {
        manager.popNotification(token, post(postId = 51))

        assertEquals(chat, postedChannel(conversation))
    }

    @Test
    fun `an announcement uses the announcement channel`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))

        assertEquals(announcement, postedChannel(conversation))
    }

    @Test
    fun `a mention uses the mention channel`() = runTest {
        manager.popNotification(token, mention(postId = 51))

        assertEquals(mention, postedChannel(conversation))
    }

    @Test
    fun `an answer in a thread uses the chat channel`() = runTest {
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))

        assertEquals(chat, postedChannel(PushCommunicationKey(PushCommunicationKind.THREAD, 51)))
    }

    @Test
    fun `channel management uses the misc channel`() = runTest {
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, postId = null, notificationId = 90)
        )

        assertEquals(misc, posted(dao.getCommunications().single()).channelId)
    }

    @Test
    fun `the channel follows the latest push`() = runTest {
        manager.popNotification(token, post(postId = 51))
        assertEquals(chat, postedChannel(conversation))

        manager.popNotification(token, mention(postId = 52))
        assertEquals(mention, postedChannel(conversation))

        manager.popNotification(token, post(postId = 53))
        assertEquals(chat, postedChannel(conversation))
    }

    @Test
    fun `a silent update keeps the channel of the shown notification`() = runTest {
        manager.popNotification(token, post(postId = 51))
        manager.popNotification(token, mention(postId = 52))
        assertEquals(mention, postedChannel(conversation))

        manager.repopNotification(token, conversation)
        assertEquals(mention, postedChannel(conversation))

        val stored = dao.getCommunication(conversation.kind, conversation.id)
        manager.addSelfMessage(token, conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())
        assertEquals(mention, postedChannel(conversation))
        assertEquals(3, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
    }

    @Test
    fun `a silent update of a notification that is no longer shown keeps the class of the latest push`() = runTest {
        manager.popNotification(token, post(postId = 51))
        manager.popNotification(token, mention(postId = 52))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        NotificationManagerCompat.from(context).cancel(stored.notificationId)
        assertNull(activeNotifications().singleOrNull { it.id == stored.notificationId })

        manager.repopNotification(token, conversation)

        assertEquals(mention, postedChannel(conversation))
    }

    @Test
    fun `after a restart a silent update keeps the channel of the shown notification`() = runTest {
        manager.popNotification(token, post(postId = 51))
        manager.popNotification(token, mention(postId = 52))

        restartedManager().repopNotification(token, conversation)

        assertEquals(mention, postedChannel(conversation))
    }

    @Test
    fun `after a restart a silent update of a notification that is no longer shown falls back to the stored type`() = runTest {
        manager.popNotification(token, post(postId = 51))
        manager.popNotification(token, mention(postId = 52))
        val stored = dao.getCommunication(conversation.kind, conversation.id)
        NotificationManagerCompat.from(context).cancel(stored.notificationId)
        assertNull(activeNotifications().singleOrNull { it.id == stored.notificationId })

        restartedManager().repopNotification(token, conversation)

        // The stored type is the one of the first push. The update is silent and the user had dismissed it.
        assertEquals(chat, postedChannel(conversation))
    }

    @Test
    fun `a silent update that was prepared before a mention does not overwrite its channel`() = runBlocking {
        manager.popNotification(token, post(postId = 51, authorImageUrl = "/images/author.png"))
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        suspendFirstImageLoad(loading, release)

        val repop = launch(Dispatchers.IO) { manager.repopNotification(token, conversation) }
        try {
            withTimeout(5_000) { loading.await() }
            withTimeout(5_000) { manager.popNotification(token, mention(postId = 52, authorImageUrl = "/images/author.png")) }
            release.complete(Unit)
            withTimeout(5_000) { repop.join() }

            assertEquals(mention, postedChannel(conversation))
        } finally {
            releaseAndJoin(listOf(release), listOf(repop))
        }
    }

    @Test
    fun `a silent update during the preparation of a mention does not overwrite its channel`() = runBlocking {
        manager.popNotification(token, post(postId = 51, authorImageUrl = "/images/author.png"))
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        suspendFirstImageLoad(loading, release)

        val pop = launch(Dispatchers.IO) {
            manager.popNotification(token, mention(postId = 52, authorImageUrl = "/images/author.png"))
        }
        try {
            withTimeout(5_000) { loading.await() }
            withTimeout(5_000) { manager.repopNotification(token, conversation) }
            release.complete(Unit)
            withTimeout(5_000) { pop.join() }

            assertEquals(mention, postedChannel(conversation))
        } finally {
            releaseAndJoin(listOf(release), listOf(pop))
        }
    }

    @Test
    fun `a silent update prepared after a mention was stored does not overwrite its channel once it is shown`() = runBlocking {
        manager.popNotification(token, post(postId = 51, authorImageUrl = "/images/author.png"))
        val mentionLoading = CompletableDeferred<Unit>()
        val mentionRelease = CompletableDeferred<Unit>()
        val repopLoading = CompletableDeferred<Unit>()
        val repopRelease = CompletableDeferred<Unit>()
        suspendImageLoads(mentionLoading to mentionRelease, repopLoading to repopRelease)

        val pop = launch(Dispatchers.IO) {
            manager.popNotification(token, mention(postId = 52, authorImageUrl = "/images/author.png"))
        }
        val launched = mutableListOf(pop)
        try {
            withTimeout(5_000) { mentionLoading.await() }
            // The silent update already sees the stored mention, but the mention is not shown yet.
            val repop = launch(Dispatchers.IO) { manager.repopNotification(token, conversation) }
            launched.add(repop)
            withTimeout(5_000) { repopLoading.await() }
            mentionRelease.complete(Unit)
            withTimeout(5_000) { pop.join() }
            assertEquals(mention, postedChannel(conversation))
            repopRelease.complete(Unit)
            withTimeout(5_000) { repop.join() }

            assertEquals(mention, postedChannel(conversation))
        } finally {
            releaseAndJoin(listOf(mentionRelease, repopRelease), launched)
        }
    }

    @Test
    fun `an own reply during the preparation of a mention keeps the mention channel`() = runBlocking {
        manager.popNotification(token, post(postId = 51, authorImageUrl = "/images/author.png"))
        assertEquals(chat, postedChannel(conversation))
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        suspendFirstImageLoad(loading, release)

        val pop = launch(Dispatchers.IO) {
            manager.popNotification(token, mention(postId = 52, authorImageUrl = "/images/author.png"))
        }
        try {
            withTimeout(5_000) { loading.await() }
            // The own reply already contains the mention, which is still shown in the chat channel.
            val stored = dao.getCommunication(conversation.kind, conversation.id)
            withTimeout(5_000) {
                manager.addSelfMessage(token, conversation, stored.notificationId, "5", "Markus Paulsen", null, "my answer", Clock.System.now())
            }
            release.complete(Unit)
            // The mention is dropped, because the own reply is newer.
            withTimeout(5_000) { pop.join() }

            assertEquals(mention, postedChannel(conversation))
        } finally {
            releaseAndJoin(listOf(release), listOf(pop))
        }
    }

    @Test
    fun `a silent update right after a mention uses the mention class while the system still reports the old channel`() = runTest {
        var staleNotifications: List<StatusBarNotification>? = null
        val staleManager = CommunicationNotificationManagerImpl(
            context = context,
            dbProvider = databaseProvider,
            artemisImageProvider = artemisImageProvider,
            accountDataService = accountDataService,
            sessionGate = sessions.gate,
            shortcutPublisher = shortcutPublisher,
            notificationImages = NotificationImages { _, _ -> null },
            imageFiles = mockk(relaxed = true),
            pdfPreviews = mockk(relaxed = true),
            activeNotifications = ActiveNotificationsProvider {
                staleNotifications ?: context.getSystemService(NotificationManager::class.java).activeNotifications.toList()
            }
        )
        staleManager.popNotification(token, post(postId = 51))
        // The system has not yet processed the mention that is posted next.
        staleNotifications = context.getSystemService(NotificationManager::class.java).activeNotifications.toList()
        staleManager.popNotification(token, mention(postId = 52))

        staleManager.repopNotification(token, conversation)

        assertEquals(mention, postedChannel(conversation))
    }

    @Test
    fun `a silent update is posted without alerting the children of its group`() = runTest {
        manager.popNotification(token, post(postId = 51))
        assertEquals(Notification.GROUP_ALERT_ALL, posted(stored()).groupAlertBehavior)

        manager.repopNotification(token, conversation)

        // A silent child of a group only lets the summary alert, which never alerts itself.
        assertEquals(Notification.GROUP_ALERT_SUMMARY, posted(stored()).groupAlertBehavior)
    }

    @Test
    fun `a mention of an announcement that is already shown adds no message and does not post again`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))
        val shown = posted(stored())

        manager.popNotification(token, mention(postId = 51))

        assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(announcement, postedChannel(conversation))
        assertSame(shown, posted(stored()))
        // The announcement is never downgraded, it still offers no reply.
        assertFalse(stored().supportsReply)
    }

    @Test
    fun `an announcement of a mention that is already shown moves it to the announcement channel silently`() = runTest {
        manager.popNotification(token, mention(postId = 51))
        assertEquals(Notification.GROUP_ALERT_ALL, posted(stored()).groupAlertBehavior)

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))

        assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(announcement, postedChannel(conversation))
        assertEquals(Notification.GROUP_ALERT_SUMMARY, posted(stored()).groupAlertBehavior)
        // An announcement cannot be answered with a new top-level message, it can still be marked as read and muted.
        assertFalse(stored().supportsReply)
        assertEquals(2, posted(stored()).actions.size)
        assertTrue(posted(stored()).actions.none { action -> !action.remoteInputs.isNullOrEmpty() })

        // A later silent update keeps the higher class.
        manager.repopNotification(token, conversation)
        assertEquals(announcement, postedChannel(conversation))
    }

    @Test
    fun `an announcement of a mention that is still being prepared leaves one alerting post on the announcement channel`() = runBlocking {
        val loading = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        suspendFirstImageLoad(loading, release)

        val pop = launch(Dispatchers.IO) {
            manager.popNotification(token, mention(postId = 51, authorImageUrl = "/images/author.png"))
        }
        try {
            withTimeout(5_000) { loading.await() }
            withTimeout(5_000) {
                manager.popNotification(
                    token,
                    notification(
                        StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
                        postId = 51,
                        authorImageUrl = "/images/author.png"
                    )
                )
            }
            release.complete(Unit)
            withTimeout(5_000) { pop.join() }

            assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
            val shown = posted(stored())
            assertEquals(announcement, shown.channelId)
            // The mention is still the one post that alerts, now in the announcement channel and without a reply.
            assertEquals(Notification.GROUP_ALERT_ALL, shown.groupAlertBehavior)
            assertEquals(2, shown.actions.size)
            assertTrue(shown.actions.none { action -> !action.remoteInputs.isNullOrEmpty() })
        } finally {
            releaseAndJoin(listOf(release), listOf(pop))
        }
    }

    @Test
    fun `the alert of a mention is kept when the build that took it over is cancelled`() = runBlocking {
        val mentionLoading = CompletableDeferred<Unit>()
        val releaseMention = CompletableDeferred<Unit>()
        val announcementLoading = CompletableDeferred<Unit>()
        val releaseAnnouncement = CompletableDeferred<Unit>()
        suspendImageLoads(mentionLoading to releaseMention, announcementLoading to releaseAnnouncement)

        val mention = launch(Dispatchers.IO) {
            manager.popNotification(token, mention(postId = 51, authorImageUrl = "/images/author.png"))
        }
        val announcement = launch(Dispatchers.IO) {
            withTimeout(5_000) { mentionLoading.await() }
            manager.popNotification(
                token,
                notification(
                    StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION,
                    postId = 51,
                    authorImageUrl = "/images/author.png"
                )
            )
        }
        try {
            // The newer build, which would give the alert in place of the mention, is cancelled while it is prepared.
            withTimeout(5_000) { announcementLoading.await() }
            announcement.cancelAndJoin()
            releaseMention.complete(Unit)
            withTimeout(5_000) { mention.join() }

            val shown = posted(stored())
            assertEquals(Notification.GROUP_ALERT_ALL, shown.groupAlertBehavior)
        } finally {
            releaseAndJoin(listOf(releaseMention, releaseAnnouncement), listOf(mention, announcement))
        }
    }

    @Test
    fun `a reply to a mention that turned out to be an announcement sends nothing`() = runTest {
        val createPostService: CreatePostService = mockk(relaxed = true)
        startKoin {
            modules(
                module {
                    single<PushCommunicationDatabaseProvider> { databaseProvider }
                    single<CommunicationNotificationManager> { manager }
                    single { createPostService }
                    single<SessionGate> { sessions.gate }
                }
            )
        }
        try {
            manager.popNotification(token, mention(postId = 51))
            ReplyReceiver().handle(context, replyIntent(stored().notificationId, "first"))
            coVerify(exactly = 1) { createPostService.enqueueCreatePostInCommit(token, 3, 11, "first", any()) }

            manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))
            ReplyReceiver().handle(context, replyIntent(stored().notificationId, "second"))

            coVerify(exactly = 0) { createPostService.enqueueCreatePostInCommit(any(), any(), any(), "second", any()) }
        } finally {
            stopKoin()
        }
    }

    @Test
    fun `a mention of the same answer in a thread moves it to the mention channel silently`() = runTest {
        val thread = PushCommunicationKey(PushCommunicationKind.THREAD, 51)
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 17))
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION, postId = 51, replyId = 17))

        assertEquals(1, dao.getCommunicationMessages(thread.kind, thread.id).size)
        assertEquals(mention, postedChannel(thread))
        assertEquals(Notification.GROUP_ALERT_SUMMARY, posted(dao.getCommunication(thread.kind, thread.id)).groupAlertBehavior)

        // Another answer in the same thread is a new message.
        manager.popNotification(token, notification(ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION, postId = 51, replyId = 18))
        assertEquals(2, dao.getCommunicationMessages(thread.kind, thread.id).size)
        assertEquals(chat, postedChannel(thread))
    }

    @Test
    fun `a mention of another post after an announcement follows the latest push and alerts`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))

        manager.popNotification(token, mention(postId = 52))

        assertEquals(2, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(mention, postedChannel(conversation))
        assertEquals(Notification.GROUP_ALERT_ALL, posted(stored()).groupAlertBehavior)
    }

    @Test
    fun `an announcement of another post after a mention makes the conversation an announcement channel`() = runTest {
        manager.popNotification(token, mention(postId = 51))
        assertTrue(stored().supportsReply)

        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 52))

        assertEquals(2, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(announcement, postedChannel(conversation))
        assertEquals(Notification.GROUP_ALERT_ALL, posted(stored()).groupAlertBehavior)
        assertFalse(stored().supportsReply)
        assertTrue(posted(stored()).actions.none { action -> !action.remoteInputs.isNullOrEmpty() })

        // A later post follows the latest push, the conversation stays an announcement channel.
        manager.popNotification(token, mention(postId = 53))
        assertEquals(mention, postedChannel(conversation))
        assertFalse(stored().supportsReply)
    }

    @Test
    fun `a push for a post of a deleted communication is a new message`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))
        manager.deleteConversationCommunications(courseId = 3, conversationId = 11)

        manager.popNotification(token, mention(postId = 51))

        assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(mention, postedChannel(conversation))
        assertEquals(Notification.GROUP_ALERT_ALL, posted(stored()).groupAlertBehavior)
    }

    @Test
    fun `a post that was shown before the session ended is shown again after the next login`() = runTest {
        manager.popNotification(token, post(postId = 51))
        // The end of a session removes the stored communications without the manager.
        sessions.logout()
        dao.deleteAll()
        NotificationManagerCompat.from(context).cancelAll()

        val nextToken = sessions.login().token
        manager.popNotification(nextToken, post(postId = 51))

        assertEquals(1, dao.getCommunicationMessages(conversation.kind, conversation.id).size)
        assertEquals(chat, postedChannel(conversation))
    }

    @Test
    fun `the summary does not alert when its children sit in different channels`() = runTest {
        manager.popNotification(token, notification(StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION, postId = 51))
        manager.popNotification(
            token,
            notification(StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION, postId = null, notificationId = 90)
        )

        assertEquals(
            setOf(announcement, misc),
            activeNotifications().map { it.notification.channelId }.toSet()
        )
        val summary = context.getSystemService(NotificationManager::class.java).activeNotifications
            .single { it.tag != null }
            .notification
        // On API 26+ sound and vibration belong to the channel, only the group alert behaviour keeps the summary quiet.
        assertEquals(Notification.GROUP_ALERT_CHILDREN, summary.groupAlertBehavior)
    }

    /**
     * A manager as after a restart of the process: the stored communications are kept, the memory is not.
     */
    private fun restartedManager() = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = databaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService,
        sessionGate = sessions.gate,
        shortcutPublisher = shortcutPublisher,
        notificationImages = NotificationImages { _, _ -> null },
        imageFiles = mockk(relaxed = true),
        pdfPreviews = mockk(relaxed = true)
    )

    /**
     * Releases every gate, so that no job stays blocked inside the image load, then stops and waits for the jobs.
     */
    private suspend fun releaseAndJoin(releases: List<CompletableDeferred<Unit>>, jobs: List<Job>) {
        releases.forEach { release -> release.complete(Unit) }
        jobs.forEach { job -> job.cancelAndJoin() }
    }

    /**
     * Only the first image load waits, every later load returns at once.
     */
    private fun suspendFirstImageLoad(loading: CompletableDeferred<Unit>, release: CompletableDeferred<Unit>) =
        suspendImageLoads(loading to release)

    /**
     * The n-th image load signals the n-th loading and waits for the n-th release, every later load returns at once.
     */
    private fun suspendImageLoads(vararg gates: Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>>) {
        val calls = AtomicInteger(0)
        coEvery { artemisImageProvider.loadArtemisImage(any(), any()) } coAnswers {
            val gate = gates.getOrNull(calls.getAndIncrement())
            if (gate != null) {
                gate.first.complete(Unit)
                gate.second.await()
            }
            mockk<ErrorResult>(relaxed = true)
        }
    }

    private fun activeNotifications() =
        context.getSystemService(NotificationManager::class.java).activeNotifications.filter { it.tag == null }

    private fun posted(communication: PushCommunicationEntity): Notification =
        activeNotifications().single { it.id == communication.notificationId }.notification

    private fun replyIntent(notificationId: Int, text: String): Intent {
        val intent = Intent()
            .putExtra(BaseCommunicationNotificationReceiver.KIND, conversation.kind.name)
            .putExtra(BaseCommunicationNotificationReceiver.PARENT_ID, conversation.id)
            .putExtra(BaseCommunicationNotificationReceiver.NOTIFICATION_ID, notificationId)
        NotificationSession.put(intent, token)
        val remoteInput = RemoteInput.Builder(ReplyReceiver.REPLY_INTENT_KEY).build()
        RemoteInput.addResultsToIntent(
            arrayOf(remoteInput),
            intent,
            Bundle().apply { putCharSequence(ReplyReceiver.REPLY_INTENT_KEY, text) }
        )
        return intent
    }

    private suspend fun stored(): PushCommunicationEntity = dao.getCommunication(conversation.kind, conversation.id)

    private suspend fun postedChannel(key: PushCommunicationKey): String =
        posted(dao.getCommunication(key.kind, key.id)).channelId

    private fun post(
        postId: Long,
        channelId: Long = 11,
        channelType: String = "channel",
        authorImageUrl: String? = null
    ) = notification(
        StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
        postId = postId,
        channelId = channelId,
        channelType = channelType,
        authorImageUrl = authorImageUrl
    )

    private fun mention(
        postId: Long,
        authorImageUrl: String? = null
    ) = notification(
        ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION,
        postId = postId,
        authorImageUrl = authorImageUrl
    )

    private fun dto(
        type: NotificationType,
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
        flatParameters = CourseNotificationParameters(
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
