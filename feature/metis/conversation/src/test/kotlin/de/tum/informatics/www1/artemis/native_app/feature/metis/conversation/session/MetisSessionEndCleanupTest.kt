package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Operation
import androidx.work.WorkManager
import com.google.common.util.concurrent.ListenableFuture
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl.ReplyTextStorageServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.CreateClientSidePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.SendConversationPostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.MetisDatabaseProvider
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class MetisSessionEndCleanupTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `the cleanup and the hard purge cancel post work and delete conversations, drafts and shared content`() = runBlocking {
        val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))
        val token = sessions.login().token
        val drafts = ReplyTextStorageServiceImpl(context, sessions.gate)
        val databaseProvider: MetisDatabaseProvider = mockk {
            coEvery { metisDao.deleteAll() } just Runs
        }
        val shares = PendingConversationShares()
        val workManager = completingWorkManager()
        val cleanup = MetisSessionEndCleanup(context, databaseProvider, shares) { workManager }

        for (run in 1..2) {
            drafts.updateStoredReplyText(token, "artemis.example", 1, 2, null, "secret draft")
            shares.add(PendingConversationShares.Key("artemis.example", 1, 2), "secret share", token)
            shares.addRequest("secret share", token)

            if (run == 1) {
                cleanup.onSessionEnded(SessionToken("https://artemis.example/", "alice", 1), "jwt")
            } else {
                cleanup.hardPurge()
            }

            assertEquals("", drafts.getStoredReplyText("artemis.example", 1, 2, null))
            assertEquals(emptyMap(), shares.state.value.entries)
            assertEquals(emptyList(), shares.state.value.requests)
            coVerify(exactly = run) { databaseProvider.metisDao.deleteAll() }
            verify(exactly = run) { workManager.cancelAllWorkByTag(CreateClientSidePostWorker::class.java.name) }
            verify(exactly = run) { workManager.cancelAllWorkByTag(SendConversationPostWorker::class.java.name) }
        }
    }

    private fun completingWorkManager(): WorkManager {
        val future: ListenableFuture<Operation.State.SUCCESS> = mockk {
            every { isDone } returns true
            every { get() } returns Operation.SUCCESS
        }
        val operation: Operation = mockk {
            every { result } returns future
        }
        return mockk {
            every { cancelAllWorkByTag(any()) } returns operation
        }
    }
}
