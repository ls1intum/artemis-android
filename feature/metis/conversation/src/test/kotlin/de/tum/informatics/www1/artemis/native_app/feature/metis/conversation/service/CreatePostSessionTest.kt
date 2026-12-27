package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionWork
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.impl.CreatePostServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.CreateClientSidePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.SendConversationPostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * Posts are only accepted for the current session, and their work only runs for the session that scheduled it.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CreatePostSessionTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    private val tokenA: SessionToken = runBlocking { sessions.login("alice") }.token

    @Test
    fun `a post of an ended session is rejected without enqueueing work`() = runBlocking {
        val service = CreatePostServiceImpl(context, sessions.gate)
        sessions.logout()
        sessions.login("bob")

        // WorkManager is not initialized in this test, enqueueing would throw.
        assertFalse(service.createPost(tokenA, 1, 2, "hello"))
        assertFalse(service.createAnswerPost(tokenA, 1, 2, 3, "hello"))
        assertFalse(service.retryCreatePost(tokenA, 1, 2, "client-id", "hello"))
        assertFalse(service.retryCreateAnswerPost(tokenA, 1, 2, 3, "client-id", "hello"))
    }

    @Test
    fun `the work input names the session that scheduled the post`() {
        val input = BaseCreatePostWorker.createWorkInput(
            token = tokenA,
            courseId = 1,
            conversationId = 2,
            clientSidePostId = "client-id",
            content = "hello",
            postType = BaseCreatePostWorker.PostType.POST,
            parentPostId = null
        )

        assertEquals(tokenA, SessionWork.readSessionToken(input))
    }

    @Test
    fun `post work of another session fails without storing anything`() = runBlocking {
        sessions.logout()
        sessions.login("bob")
        val storage: MetisStorageService = mockk(relaxed = true)

        val result = createClientSidePostWorker(postInput(tokenA), storage).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        coVerify(exactly = 0) { storage.insertClientSidePost(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `post work of an older app version without a session fails without storing anything`() = runBlocking {
        val storage: MetisStorageService = mockk(relaxed = true)
        val legacyInput = Data.Builder()
            .putAll(postInput(tokenA).keyValueMap.filterKeys { key -> !key.startsWith("session_") })
            .build()

        val result = createClientSidePostWorker(legacyInput, storage).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        coVerify(exactly = 0) { storage.insertClientSidePost(any(), any(), any(), any(), any()) }
    }

    @Test
    fun `post work of the current session stores the post for that session`() = runBlocking {
        val storage: MetisStorageService = mockk {
            coEvery { insertClientSidePost(any(), any(), any(), any(), any()) } returns true
        }

        val result = createClientSidePostWorker(postInput(tokenA), storage).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        coVerify(exactly = 1) { storage.insertClientSidePost(tokenA, "artemis.example", any(), any(), "client-id") }
    }

    @Test
    fun `a post whose session ends between the validation and the request is not sent`() = runBlocking {
        val conversationService: ConversationService = mockk()
        // The session ends right after the worker validated it, before the first request.
        val host = flow {
            sessions.logout()
            emit("artemis.example")
        }

        val result = sendPostWorker(conversationService, host, runAttemptCount = 0).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        coVerify(exactly = 0) { conversationService.getConversations(any(), any(), any()) }
    }

    @Test
    fun `the failure notification of a post is shown for the current session`() = runBlocking {
        val conversationService: ConversationService = mockk {
            coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Failure(RuntimeException("offline"))
        }

        val result = sendPostWorker(conversationService, flowOf("artemis.example"), runAttemptCount = 6).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        assertEquals(1, notificationManager().activeNotifications.size)
    }

    @Test
    fun `the failure notification of a post is not shown once its session ended`() = runBlocking {
        val conversationService: ConversationService = mockk {
            coEvery { getConversations(any(), any(), any()) } coAnswers {
                // The session ends while the last attempt is waiting for the server.
                sessions.logout()
                NetworkResponse.Failure<List<Conversation>>(RuntimeException("offline"))
            }
        }

        val result = sendPostWorker(conversationService, flowOf("artemis.example"), runAttemptCount = 6).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        assertEquals(0, notificationManager().activeNotifications.size)
    }

    private fun notificationManager() = context.getSystemService(NotificationManager::class.java)

    private fun sendPostWorker(
        conversationService: ConversationService,
        host: Flow<String>,
        runAttemptCount: Int
    ): SendConversationPostWorker {
        val input = postInput(tokenA)
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns input
            every { this@mockk.runAttemptCount } returns runAttemptCount
        }
        val serverConfigurationService: ServerConfigurationService = mockk {
            every { this@mockk.host } returns host
        }
        return SendConversationPostWorker(
            appContext = context,
            params = parameters,
            metisModificationService = mockk(),
            metisStorageService = mockk(),
            metisService = mockk(),
            serverConfigurationService = serverConfigurationService,
            conversationService = conversationService,
            sessionGate = sessions.gate
        )
    }

    private fun postInput(token: SessionToken) = BaseCreatePostWorker.createWorkInput(
        token = token,
        courseId = 1,
        conversationId = 2,
        clientSidePostId = "client-id",
        content = "hello",
        postType = BaseCreatePostWorker.PostType.POST,
        parentPostId = null
    )

    private fun createClientSidePostWorker(input: Data, storage: MetisStorageService): CreateClientSidePostWorker {
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns input
        }
        val serverConfigurationService: ServerConfigurationService = mockk {
            every { host } returns flowOf("artemis.example")
        }
        return CreateClientSidePostWorker(
            appContext = context,
            params = parameters,
            accountDataService = mockk { coEvery { getCachedAccountData() } returns null },
            metisStorageService = storage,
            serverConfigurationService = serverConfigurationService,
            sessionGate = sessions.gate
        )
    }
}
