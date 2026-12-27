package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.impl.WorkManagerImpl
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationTestDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.UnsubscribeFromNotificationsWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.WorkManagerPushNotificationJobService
import io.mockk.Runs
import io.mockk.coEvery
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Runs against a real WorkManager: an upload of the device configuration scheduled after a session ended must not
 * replace or cancel the pending unsubscribe of that session.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class UnsubscribeUploadInterleavingTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @After
    fun tearDown() {
        WorkManagerImpl.setDelegate(null)
    }

    @Test
    fun `a later upload keeps the pending unsubscribe`() = runBlocking {
        val workManager = installWorkManager()
        val jobService = WorkManagerPushNotificationJobService(context)
        val journal = InMemoryPushTokenJournal()
        val configurationService: PushNotificationConfigurationService = mockk {
            every { firebaseToken } returns flowOf("fcm-token")
            coEvery { deleteAESKey() } just Runs
        }
        val cleanup = PushSessionEndCleanup(
            context,
            jobService,
            configurationService,
            journal,
            PushCommunicationTestDatabaseProvider(context),
            mockk(relaxed = true),
            mockk(relaxed = true),
            mockk(relaxed = true)
        )

        cleanup.onSessionEnded(SessionToken("https://artemis.example/", "alice", 1), "jwt")
        val unsubscribe = pendingUnsubscribes(workManager).single()

        jobService.scheduleUploadPushNotificationDeviceConfigurationToServer()

        val afterUpload = workManager.getWorkInfoById(unsubscribe.id).get(5, TimeUnit.SECONDS)!!
        assertFalse(afterUpload.state.isFinished)
        assertTrue(afterUpload.state != WorkInfo.State.CANCELLED)
        assertEquals(listOf(unsubscribe.id), pendingUnsubscribes(workManager).map { it.id })
        val operationId = journal.outstanding.values.single().single()
        val name = workManager.getWorkInfosForUniqueWork(
            WorkManagerPushNotificationJobService.unsubscribeWorkName(
                "https://artemis.example/",
                "alice",
                hashFirebaseToken("fcm-token"),
                operationId
            )
        ).get(5, TimeUnit.SECONDS)
        assertEquals(listOf(unsubscribe.id), name.map { it.id })
    }

    private fun pendingUnsubscribes(workManager: WorkManagerImpl): List<WorkInfo> =
        workManager.getWorkInfosByTag(UnsubscribeFromNotificationsWorker::class.java.name)
            .get(5, TimeUnit.SECONDS)
            .filter { !it.state.isFinished }

    private fun installWorkManager(): WorkManagerImpl {
        val configuration = Configuration.Builder()
            .setWorkerFactory(PendingForeverWorkerFactory())
            .build()
        val workManager = WorkManagerImpl(context, configuration)
        WorkManagerImpl.setDelegate(workManager)
        return workManager
    }

    private class PendingForeverWorkerFactory : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters
        ): ListenableWorker = PendingForeverWorker(appContext, workerParameters)
    }

    private class PendingForeverWorker(appContext: Context, params: WorkerParameters) :
        CoroutineWorker(appContext, params) {
        override suspend fun doWork(): Result = awaitCancellation()
    }
}
