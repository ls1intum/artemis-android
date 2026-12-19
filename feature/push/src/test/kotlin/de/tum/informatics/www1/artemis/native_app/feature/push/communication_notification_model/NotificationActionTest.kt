package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import androidx.core.app.RemoteInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.Data
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkContinuation
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostConfigurationBlock
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.saved_posts.service.SavedPostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.SavedPostPostingType
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.delete.DeleteNotificationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkAsReadReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.ReplyReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply.UpdateReplyNotificationWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.save.SaveMessageReceiver
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.save.SaveMessageWorker
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.time.Clock

/**
 * The actions of a notification address the notification by its key and its notification id.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NotificationActionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    private val manager: CommunicationNotificationManager = mockk(relaxed = true)
    private val createPostService: CreatePostService = mockk(relaxed = true)

    private val conversation = PushCommunicationKey(PushCommunicationKind.CONVERSATION, 11)
    private val thread = PushCommunicationKey(PushCommunicationKind.THREAD, 51)

    @Before
    fun setUp() {
        startKoin {
            modules(
                module {
                    single<PushCommunicationDatabaseProvider> { databaseProvider }
                    single { manager }
                    single { createPostService }
                }
            )
        }
    }

    @After
    fun tearDown() {
        stopKoin()
        databaseProvider.database.close()
    }

    @Test
    fun `reply to a conversation creates a top-level message and updates the conversation notification`() = runTest {
        store(conversation, notificationId = 7, postId = -1)
        val configure = slot<CreatePostConfigurationBlock>()
        ReplyReceiver().handle(context, replyIntent(conversation, notificationId = 7, text = "hello"))
        verify { createPostService.createPost(3, 11, "hello", any(), capture(configure)) }

        val input = chainedWorkInput(configure.captured)
        assertEquals(BaseCreatePostWorker.PostType.POST.name, input.getString(BaseCreatePostWorker.KEY_POST_TYPE))
        assertEquals(false, BaseCreatePostWorker.KEY_PARENT_POST_ID in input.keyValueMap)
        assertEquals(conversation.kind.name, input.getString("push_communication_kind"))
        assertEquals(11L, input.getLong("push_communication_id", 0))
        assertEquals(7, input.getInt("push_communication_notification_id", 0))
    }

    @Test
    fun `reply to a thread answers the root post and updates the thread notification`() = runTest {
        store(thread, notificationId = 8, postId = 51)
        val configure = slot<CreatePostConfigurationBlock>()

        ReplyReceiver().handle(context, replyIntent(thread, notificationId = 8, text = "hello"))
        verify { createPostService.createAnswerPost(3, 11, 51, "hello", any(), capture(configure)) }

        val input = chainedWorkInput(configure.captured)
        assertEquals(BaseCreatePostWorker.PostType.ANSWER_POST.name, input.getString(BaseCreatePostWorker.KEY_POST_TYPE))
        assertEquals(51L, input.getLong(BaseCreatePostWorker.KEY_PARENT_POST_ID, 0))
        assertEquals(thread.kind.name, input.getString("push_communication_kind"))
        assertEquals(51L, input.getLong("push_communication_id", 0))
        assertEquals(8, input.getInt("push_communication_notification_id", 0))
    }

    @Test
    fun `reply to an announcement notification sends nothing`() = runTest {
        store(conversation, notificationId = 7, postId = -1, type = "NEW_ANNOUNCEMENT_NOTIFICATION")

        // The reply action was offered by earlier versions, the server rejects top-level posts in announcement channels.
        ReplyReceiver().handle(context, replyIntent(conversation, notificationId = 7, text = "hello"))

        coVerify(exactly = 0) { createPostService.createPost(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { createPostService.createAnswerPost(any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `actions of a replaced or cleared notification do nothing`() = runTest {
        store(conversation, notificationId = 9, postId = -1)

        ReplyReceiver().handle(context, replyIntent(conversation, notificationId = 7, text = "hello"))
        DeleteNotificationReceiver().handle(context, actionIntent(conversation, notificationId = 7))
        MarkAsReadReceiver().handle(context, actionIntent(thread, notificationId = 9))

        coVerify(exactly = 0) { createPostService.createPost(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { manager.deleteCommunication(any(), any()) }
        coVerify(exactly = 0) { manager.deleteConversationCommunicationsOf(any(), any()) }
    }

    @Test
    fun `mark as read clears the whole conversation for a conversation and only the thread for a thread`() = runTest {
        store(conversation, notificationId = 7, postId = -1)
        store(thread, notificationId = 8, postId = 51)
        // Marking a conversation as read enqueues work.
        try {
            WorkManager.initialize(context, Configuration.Builder().build())
        } catch (_: IllegalStateException) {
            // Already initialized by an earlier test in this process.
        }

        coEvery { manager.deleteConversationCommunicationsOf(conversation, 7) } returns true
        MarkAsReadReceiver().handle(context, actionIntent(conversation, notificationId = 7))
        coVerify { manager.deleteConversationCommunicationsOf(conversation, 7) }

        MarkAsReadReceiver().handle(context, actionIntent(thread, notificationId = 8))
        coVerify { manager.deleteCommunication(thread, 8) }
    }

    @Test
    fun `outdated mark as read and mute actions keep the notification that was created again`() = runTest {
        val realManager = CommunicationNotificationManagerImpl(
            context = context,
            dbProvider = databaseProvider,
            artemisImageProvider = mockk(relaxed = true),
            accountDataService = mockk { coEvery { getCachedAccountData() } returns null }
        )
        stopKoin()
        startKoin {
            modules(
                module {
                    single<PushCommunicationDatabaseProvider> { databaseProvider }
                    single<CommunicationNotificationManager> { realManager }
                }
            )
        }
        store(conversation, notificationId = 7, postId = -1)
        // The receivers read the communication, then it is cleared and created again before they continue.
        val outdated = dao.getCommunication(conversation.kind, conversation.id)
        realManager.deleteConversationCommunications(courseId = 3, conversationId = 11)
        store(conversation, notificationId = 9, postId = -1)

        MarkAsReadReceiver().onReceive(outdated, context, actionIntent(conversation, notificationId = 7))
        MuteConversationReceiver().onReceive(outdated, context, actionIntent(conversation, notificationId = 7))

        // No work was enqueued either, WorkManager is not initialized in this test.
        assertEquals(9, dao.findCommunication(conversation.kind, conversation.id)?.notificationId)
    }

    @Test
    fun `the receiver does not block the main thread while the manager is busy`() {
        store(conversation, notificationId = 7, postId = -1)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        coEvery { manager.deleteCommunication(conversation, 7) } coAnswers {
            started.complete(Unit)
            release.await()
            finished.complete(Unit)
        }

        val action = "test_delete_action"
        context.registerReceiver(DeleteNotificationReceiver(), IntentFilter(action), Context.RECEIVER_NOT_EXPORTED)
        context.sendBroadcast(actionIntent(conversation, notificationId = 7).setAction(action).setComponent(null))
        // Delivering the broadcast returns while the deletion is still suspended.
        shadowOf(Looper.getMainLooper()).idle()

        runBlocking {
            withTimeout(5_000) { started.await() }
            release.complete(Unit)
            withTimeout(5_000) { finished.await() }
        }
    }

    @Test
    fun `the reply worker adds the reply only to the notification it was sent from`() = runTest {
        val accountDataService: AccountDataService = mockk {
            coEvery { getAccountData() } returns NetworkResponse.Response(Account(id = 5L, name = "Markus Paulsen"))
        }
        coEvery { manager.hasCommunication(conversation, 7) } returns true
        coEvery { manager.hasCommunication(conversation, 9) } returns false

        val sent = worker(conversationWorkInput(notificationId = 7), accountDataService).doWork()
        coVerify { manager.addSelfMessage(conversation, 7, "5", "Markus Paulsen", null, "hello", any()) }
        assertEquals(androidx.work.ListenableWorker.Result.success(), sent)

        // The notification was cleared in the meantime: nothing to do, even without network.
        val failingAccountDataService: AccountDataService = mockk()
        val cleared = worker(conversationWorkInput(notificationId = 9), failingAccountDataService).doWork()
        assertEquals(androidx.work.ListenableWorker.Result.success(), cleared)
        coVerify(exactly = 0) { failingAccountDataService.getAccountData() }

        // Work of an older app version has no key, its notification was removed by the database migration.
        val legacy = worker(postWorkInput(), failingAccountDataService).doWork()
        assertEquals(androidx.work.ListenableWorker.Result.success(), legacy)
        coVerify(exactly = 1) { manager.addSelfMessage(any(), any(), any(), any(), any(), any(), any()) }
    }

    @Test
    fun `save enqueues the save of a message of the notification and removes the notification`() = runTest {
        initializeWorkManager()
        store(conversation, notificationId = 7, postId = -1)
        storeMessage(conversation, postId = 61)
        store(thread, notificationId = 8, postId = 51)
        storeMessage(thread, postId = 17)

        SaveMessageReceiver().handle(context, saveIntent(conversation, notificationId = 7, postId = 61))
        SaveMessageReceiver().handle(context, saveIntent(thread, notificationId = 8, postId = 17))

        // A message of a conversation is a post, a message of a thread is an answer.
        assertEquals(1, uniqueWork("save:POST:61").size)
        assertEquals(1, uniqueWork("save:ANSWER:17").size)
        coVerify { manager.deleteCommunication(conversation, 7) }
        coVerify { manager.deleteCommunication(thread, 8) }
    }

    @Test
    fun `save does nothing for a post that is not a message of the notification`() = runTest {
        initializeWorkManager()
        store(conversation, notificationId = 7, postId = -1)
        storeMessage(conversation, postId = 61)

        SaveMessageReceiver().handle(context, saveIntent(conversation, notificationId = 7, postId = 62))
        SaveMessageReceiver().handle(context, actionIntent(conversation, notificationId = 7))

        assertEquals(0, uniqueWork("save:POST:62").size)
        coVerify(exactly = 0) { manager.deleteCommunication(any(), any()) }
    }

    @Test
    fun `the save worker saves the post and retries a failed save a few times`() = runTest {
        val savedPostService: SavedPostService = mockk()
        coEvery { savedPostService.savePost(61L, SavedPostPostingType.POST, any(), any()) } returns NetworkResponse.Response(Unit)
        coEvery { savedPostService.savePost(62L, SavedPostPostingType.ANSWER, any(), any()) } returns
                NetworkResponse.Failure(IllegalStateException("offline"))

        assertEquals(ListenableWorker.Result.success(), saveWorker(savedPostService, 61, "POST", attempt = 0).doWork())
        assertEquals(ListenableWorker.Result.retry(), saveWorker(savedPostService, 62, "ANSWER", attempt = 0).doWork())
        assertEquals(
            ListenableWorker.Result.failure(),
            saveWorker(savedPostService, 62, "ANSWER", attempt = SaveMessageWorker.MAX_ATTEMPTS - 1).doWork()
        )
        // Work without a valid post is dropped without a request.
        assertEquals(ListenableWorker.Result.failure(), saveWorker(savedPostService, -1, "POST", attempt = 0).doWork())
        assertEquals(ListenableWorker.Result.failure(), saveWorker(savedPostService, 61, "UNKNOWN", attempt = 0).doWork())
        coVerify(exactly = 1) { savedPostService.savePost(61L, any(), any(), any()) }
    }

    private fun initializeWorkManager() {
        try {
            WorkManager.initialize(context, Configuration.Builder().build())
        } catch (_: IllegalStateException) {
            // Already initialized by an earlier test in this process.
        }
    }

    private fun uniqueWork(name: String) = WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()

    private fun saveIntent(key: PushCommunicationKey, notificationId: Int, postId: Long) =
        actionIntent(key, notificationId).putExtra(SaveMessageReceiver.POST_ID, postId)

    private fun storeMessage(key: PushCommunicationKey, postId: Long) = runBlocking {
        dao.insertCommunicationMessage(
            CommunicationMessageEntity(
                communicationKind = key.kind,
                communicationParentId = key.id,
                text = "text",
                authorId = "6",
                authorName = "Other Person",
                authorImageUrl = null,
                date = Clock.System.now(),
                postId = postId
            )
        )
    }

    private fun saveWorker(
        savedPostService: SavedPostService,
        postId: Long,
        postingType: String,
        attempt: Int
    ): SaveMessageWorker {
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns workDataOf(
                SaveMessageWorker.KEY_POST_ID to postId,
                SaveMessageWorker.KEY_POSTING_TYPE to postingType
            )
            every { runAttemptCount } returns attempt
        }
        val artemisContextProvider: ArtemisContextProvider = mockk {
            every { stateFlow } returns MutableStateFlow<ArtemisContext>(ArtemisContextImpl.Empty)
        }
        return SaveMessageWorker(context, parameters, artemisContextProvider, savedPostService)
    }

    private fun store(
        key: PushCommunicationKey,
        notificationId: Int,
        postId: Long,
        type: String = "NEW_POST_NOTIFICATION"
    ) = runBlocking {
        dao.insertPushCommunication(
            PushCommunicationEntity(
                kind = key.kind,
                parentId = key.id,
                notificationId = notificationId,
                notificationTypeString = type,
                courseTitle = "Test Course",
                containerTitle = "random",
                targetString = """{"message":"new-message","entity":"message","id":$postId,"course":3,"conversation":11}""",
                conversationTypeString = "channel"
            )
        )
    }

    private fun actionIntent(key: PushCommunicationKey, notificationId: Int) = Intent()
        .putExtra(BaseCommunicationNotificationReceiver.KIND, key.kind.name)
        .putExtra(BaseCommunicationNotificationReceiver.PARENT_ID, key.id)
        .putExtra(BaseCommunicationNotificationReceiver.NOTIFICATION_ID, notificationId)

    private fun replyIntent(key: PushCommunicationKey, notificationId: Int, text: String): Intent {
        val intent = actionIntent(key, notificationId)
        val remoteInput = RemoteInput.Builder(ReplyReceiver.REPLY_INTENT_KEY).build()
        RemoteInput.addResultsToIntent(
            arrayOf(remoteInput),
            intent,
            Bundle().apply { putCharSequence(ReplyReceiver.REPLY_INTENT_KEY, text) }
        )
        return intent
    }

    private fun chainedWorkInput(configure: CreatePostConfigurationBlock): Data {
        val chained = slot<OneTimeWorkRequest>()
        val continuation: WorkContinuation = mockk(relaxed = true)
        every { continuation.then(capture(chained)) } returns continuation

        configure(continuation, "client-side-id")

        val request: WorkRequest = chained.captured
        assertEquals(UpdateReplyNotificationWorker::class.java.name, request.workSpec.workerClassName)
        assertEquals("client-side-id", request.workSpec.input.getString(BaseCreatePostWorker.KEY_CLIENT_SIDE_POST_ID))
        return request.workSpec.input
    }

    private fun postWorkInput() = BaseCreatePostWorker.createWorkInput(
        courseId = 3,
        conversationId = 11,
        clientSidePostId = "client-side-id",
        content = "hello",
        postType = BaseCreatePostWorker.PostType.POST,
        parentPostId = null
    )

    private fun conversationWorkInput(notificationId: Int) =
        UpdateReplyNotificationWorker.createWorkInput(postWorkInput(), conversation, notificationId)

    private fun worker(input: Data, accountDataService: AccountDataService): UpdateReplyNotificationWorker {
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns input
        }
        return UpdateReplyNotificationWorker(context, parameters, accountDataService, manager)
    }
}
