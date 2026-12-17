package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.impl

import android.content.Context
import android.os.Looper
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.CreateClientSidePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.SendConversationPostWorker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/**
 * Runs the real work chains of [CreatePostServiceImpl] in a test WorkManager. Only the workers that would touch the
 * database or the network are replaced by fakes; the send worker counts how often it was started.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CreatePostServiceImplTest {

    private val context: Context = RuntimeEnvironment.getApplication()

    private val sendRuns = AtomicInteger(0)

    @Volatile
    private var sendResult: ListenableWorker.Result = ListenableWorker.Result.success()

    @Volatile
    private var sendGate: CompletableDeferred<Unit>? = null

    private lateinit var workManager: WorkManager

    private lateinit var service: CreatePostServiceImpl

    @Before
    fun setUp() {
        val configuration = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(SynchronousExecutor())
            .setWorkerFactory(FakeWorkerFactory())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, configuration)
        workManager = WorkManager.getInstance(context)
        service = CreatePostServiceImpl(context)
    }

    @After
    fun tearDown() {
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    @Test
    fun `retry while the send is pending does not cancel it`() {
        val postId = createPost()
        val send = awaitSend(postId, WorkInfo.State.ENQUEUED)

        retry(postId)

        val sendAfterRetry = findSend(postId)
        assertEquals(send.id, sendAfterRetry.id)
        assertEquals(WorkInfo.State.ENQUEUED, sendAfterRetry.state)

        meetConstraints(send.id)
        awaitState(send.id, WorkInfo.State.SUCCEEDED)
        assertEquals(1, sendRuns.get())
    }

    @Test
    fun `retry while the send is running does not cancel it`() {
        val gate = CompletableDeferred<Unit>()
        sendGate = gate
        val postId = createPost()
        val send = awaitSend(postId, WorkInfo.State.ENQUEUED)
        meetConstraints(send.id)
        awaitState(send.id, WorkInfo.State.RUNNING)

        retry(postId)

        val sendAfterRetry = findSend(postId)
        assertEquals(send.id, sendAfterRetry.id)
        assertEquals(WorkInfo.State.RUNNING, sendAfterRetry.state)

        gate.complete(Unit)
        awaitState(send.id, WorkInfo.State.SUCCEEDED)
        assertEquals(1, sendRuns.get())
    }

    @Test
    fun `retry after the send itself failed sends again`() {
        sendResult = ListenableWorker.Result.failure()
        val postId = createPost()
        val failedSend = awaitSend(postId, WorkInfo.State.ENQUEUED)
        meetConstraints(failedSend.id)
        awaitState(failedSend.id, WorkInfo.State.FAILED)

        sendResult = ListenableWorker.Result.success()
        retry(postId)

        val newSend = findSend(postId)
        assertNotEquals(failedSend.id, newSend.id)
        meetConstraints(newSend.id)
        awaitState(newSend.id, WorkInfo.State.SUCCEEDED)
        assertEquals(2, sendRuns.get())
    }

    @Test
    fun `retry after a successful send whose configured child failed does not send again`() {
        val postId = createPost { then(OneTimeWorkRequestBuilder<FailingChildWorker>().build()) }
        val send = awaitSend(postId, WorkInfo.State.ENQUEUED)
        meetConstraints(send.id)
        awaitState(send.id, WorkInfo.State.SUCCEEDED)
        awaitChildFailed(postId)

        retry(postId)

        val sends = findSends(postId)
        assertEquals(listOf(send.id), sends.map { it.id })
        assertEquals(WorkInfo.State.SUCCEEDED, sends.single().state)
        assertEquals(1, sendRuns.get())
    }

    private fun createPost(
        child: androidx.work.WorkContinuation.() -> androidx.work.WorkContinuation = { this }
    ): String {
        var postId: String? = null
        service.createPost(
            courseId = COURSE_ID,
            conversationId = CONVERSATION_ID,
            content = CONTENT
        ) { clientSidePostId ->
            postId = clientSidePostId
            child()
        }
        return checkNotNull(postId)
    }

    private fun retry(postId: String) = runBlocking {
        service.retryCreatePost(
            courseId = COURSE_ID,
            conversationId = CONVERSATION_ID,
            clientSidePostId = postId,
            content = CONTENT
        )
    }

    private fun meetConstraints(workId: UUID) {
        checkNotNull(WorkManagerTestInitHelper.getTestDriver(context)).setAllConstraintsMet(workId)
    }

    private fun uniqueWork(postId: String): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork("UploadPost-$postId").get()

    private fun findSends(postId: String): List<WorkInfo> =
        uniqueWork(postId).filter { SendConversationPostWorker::class.java.name in it.tags }

    private fun findSend(postId: String): WorkInfo = findSends(postId).single()

    private fun awaitSend(postId: String, state: WorkInfo.State): WorkInfo =
        awaitCondition("send of $postId in $state") {
            findSends(postId).singleOrNull()?.takeIf { it.state == state }
        }

    private fun awaitState(workId: UUID, state: WorkInfo.State): WorkInfo =
        awaitCondition("work $workId in $state") {
            workManager.getWorkInfoById(workId).get()?.takeIf { it.state == state }
        }

    private fun awaitChildFailed(postId: String): WorkInfo =
        awaitCondition("child of $postId failed") {
            uniqueWork(postId).singleOrNull { FailingChildWorker::class.java.name in it.tags }
                ?.takeIf { it.state == WorkInfo.State.FAILED }
        }

    private fun <T : Any> awaitCondition(description: String, probe: () -> T?): T {
        val deadline = System.currentTimeMillis() + TIMEOUT_MILLIS
        while (System.currentTimeMillis() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            probe()?.let { return it }
            Thread.sleep(POLL_MILLIS)
        }
        throw AssertionError("Timed out waiting for $description")
    }

    private inner class FakeWorkerFactory : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters
        ): ListenableWorker? = when (workerClassName) {
            CreateClientSidePostWorker::class.java.name -> SucceedingWorker(appContext, workerParameters)
            SendConversationPostWorker::class.java.name -> FakeSendWorker(appContext, workerParameters)
            FailingChildWorker::class.java.name -> FailingChildWorker(appContext, workerParameters)
            else -> null
        }
    }

    private inner class FakeSendWorker(appContext: Context, params: WorkerParameters) :
        CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result {
            sendRuns.incrementAndGet()
            sendGate?.await()
            return sendResult
        }
    }

    private class SucceedingWorker(appContext: Context, params: WorkerParameters) :
        CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result = Result.success()
    }

    private class FailingChildWorker(appContext: Context, params: WorkerParameters) :
        CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result = Result.failure()
    }

    private companion object {
        const val COURSE_ID = 1L
        const val CONVERSATION_ID = 2L
        const val CONTENT = "Hello"
        const val TIMEOUT_MILLIS = 5_000L
        const val POLL_MILLIS = 10L
    }
}
