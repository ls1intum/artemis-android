package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ActiveNotificationsProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationSummary
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationTestDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.WorkManagerPushNotificationJobService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.File
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PushSessionEndCleanupTest {

    private companion object {
        private const val FIREBASE_TOKEN = "fcm-token"
        private val TOKEN_HASH = hashFirebaseToken(FIREBASE_TOKEN)
        private const val UNRELATED_SHORTCUT_ID = "unrelated"
        private val ENDED = SessionToken("https://artemis.example/", "alice", 4)
    }

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val events = mutableListOf<String>()
    private val journal = InMemoryPushTokenJournal(events)
    private val jobService = RecordingJobService(events)
    private val dbProvider = PushCommunicationTestDatabaseProvider(context)

    private val imageFolder = File(context.cacheDir, NotificationImageFiles.FOLDER)
    private val imageFiles = NotificationImageFiles(imageFolder)
    private val imagesAtEndOfRenders = mutableListOf<Boolean>()
    private val pdfPreviews: NotificationPdfPreviews = mockk {
        every { deleteAll() } answers { imagesAtEndOfRenders += imageFolder.exists() }
    }

    private fun cleanup(firebaseToken: String? = FIREBASE_TOKEN): PushSessionEndCleanup {
        val configurationService: PushNotificationConfigurationService = mockk {
            every { this@mockk.firebaseToken } returns flowOf(firebaseToken)
            coEvery { deleteAESKey() } answers { events += "deleteKey" }
        }
        return PushSessionEndCleanup(
            context,
            jobService,
            configurationService,
            journal,
            dbProvider,
            ShortcutPublisher.system(context),
            imageFiles,
            pdfPreviews
        )
    }

    @Test
    fun `the unsubscribe operation is journaled before it is enqueued`() = runBlocking {
        givenLocalState()

        cleanup().onSessionEnded(ENDED, "jwt")

        val operationId = journal.outstanding.getValue(TOKEN_HASH).single()
        assertEquals(
            listOf(
                "cancelUpload",
                "record:$operationId",
                "schedule:${ENDED.serverUrl}|alice|jwt|$FIREBASE_TOKEN|$operationId",
                "deleteKey",
                "cancelActions"
            ),
            events
        )
        assertTrue(journal.tainted.isEmpty())
        assertLocalStateRemoved()
    }

    @Test
    fun `a crash between the journal write and the enqueue leaves the operation outstanding`() = runBlocking {
        jobService.failSchedule = true

        assertFailsWith<IllegalStateException> { cleanup().onSessionEnded(ENDED, "jwt") }

        assertEquals(1, journal.outstanding.getValue(TOKEN_HASH).size)
    }

    @Test
    fun `without credentials the token is tainted instead of unsubscribed`() = runBlocking {
        givenLocalState()

        cleanup().onSessionEnded(ENDED, null)

        assertEquals(setOf(TOKEN_HASH), journal.tainted)
        assertTrue(journal.outstanding.isEmpty())
        assertTrue(events.none { it.startsWith("schedule") })
        assertLocalStateRemoved()
    }

    @Test
    fun `without a firebase token the session is still ended on the server`() = runBlocking {
        givenLocalState()

        cleanup(firebaseToken = null).onSessionEnded(ENDED, "jwt")

        assertEquals(4, events.size)
        assertTrue(events[1].startsWith("schedule:${ENDED.serverUrl}|alice|jwt|null|"), events[1])
        assertEquals(listOf("cancelUpload", "deleteKey", "cancelActions"), events - events[1])
        assertTrue(journal.outstanding.isEmpty())
        assertLocalStateRemoved()
    }

    @Test
    fun `the hard purge only deletes locally and taints the token`() = runBlocking {
        givenLocalState()

        cleanup().hardPurge()

        assertEquals(listOf("cancelUpload", "tainted:$TOKEN_HASH", "deleteKey", "cancelActions"), events)
        assertLocalStateRemoved()
    }

    @Test
    fun `the summary of a course neither counts nor names what belonged to the ended session`() = runBlocking {
        val nothingListedYet = ActiveNotificationsProvider { emptyList() }
        fun child(text: String) = NotificationCompat.Builder(context, "channel")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentText(text)
            .setGroup(CommunicationNotificationSummary.groupKey(3))
            .build()
        CommunicationNotificationSummary.reconcile(context, ENDED, 3, nothingListedYet, courseTitle = "Course", posted = 1 to child("alice"))

        cleanup().onSessionEnded(ENDED, "jwt")
        val next = SessionToken(ENDED.serverUrl, "bob", 5)
        CommunicationNotificationSummary.reconcile(context, next, 3, nothingListedYet, posted = 2 to child("bob"))
        assertTrue(NotificationManagerCompat.from(context).activeNotifications.isEmpty())

        CommunicationNotificationSummary.reconcile(context, next, 3, nothingListedYet, courseTitle = "Course", posted = 2 to child("bob"))
        val summary = NotificationManagerCompat.from(context).activeNotifications.single().notification
        assertEquals("1 new notification", summary.extras.getCharSequence(NotificationCompat.EXTRA_TEXT).toString())
        CommunicationNotificationSummary.forgetAll()
    }

    @Test
    fun `every unsubscribe operation has unique work of its own`() {
        val name = WorkManagerPushNotificationJobService.unsubscribeWorkName(
            ENDED.serverUrl,
            ENDED.loginName,
            TOKEN_HASH,
            "op-1"
        )

        assertEquals("unsubscribe_from_notifications|${ENDED.serverUrl}|alice|$TOKEN_HASH|op-1", name)
    }

    @Test
    fun `a restored or renewed session registers again only if push is enabled for its server`() = runBlocking {
        for (isEnabled in listOf(true, false)) {
            events.clear()
            val configurationService: PushNotificationConfigurationService = mockk {
                every { getArePushNotificationsEnabledFlow(ENDED.serverUrl) } returns flowOf(isEnabled)
            }
            val registration = PushRestoreRegistration(configurationService, jobService)
            val expected = if (isEnabled) listOf("scheduleUpload") else emptyList()

            registration.onRestoredAfterBootstrap(SessionSnapshot(ENDED, 1, "jwt"))
            assertEquals(expected, events)

            registration.onCredentialsRenewed(SessionSnapshot(ENDED, 2, "renewed"))
            assertEquals(expected + expected, events)
        }
    }

    private suspend fun givenLocalState() {
        dbProvider.pushCommunicationDao.insertPushCommunication(
            PushCommunicationEntity(
                kind = PushCommunicationKind.CONVERSATION,
                parentId = 1,
                notificationId = 7,
                notificationTypeString = "NEW_MESSAGE",
                courseTitle = "Course",
                containerTitle = null,
                targetString = "{}",
                conversationTypeString = null
            )
        )
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        notificationManager.createNotificationChannel(
            NotificationChannel("test", "test", NotificationManager.IMPORTANCE_DEFAULT)
        )
        NotificationManagerCompat.from(context).notify(
            7,
            NotificationCompat.Builder(context, "test").setSmallIcon(android.R.drawable.ic_dialog_info).build()
        )
        assertEquals(1, shadowOf(notificationManager).allNotifications.size)

        assertTrue(assertNotNull(imageFiles.write(7, Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888))).isFile)

        pushShortcut("conversation-scope-3-11")
        pushShortcut(UNRELATED_SHORTCUT_ID)
        assertEquals(setOf("conversation-scope-3-11", UNRELATED_SHORTCUT_ID), shortcutIds())
    }

    private fun pushShortcut(id: String) {
        ShortcutManagerCompat.pushDynamicShortcut(
            context,
            ShortcutInfoCompat.Builder(context, id)
                .setShortLabel("Other Person")
                .setLongLived(true)
                .setIntent(Intent(Intent.ACTION_VIEW))
                .build()
        )
    }

    private fun shortcutIds(): Set<String> =
        ShortcutManagerCompat.getShortcuts(context, ShortcutManagerCompat.FLAG_MATCH_DYNAMIC).map { it.id }.toSet()

    private suspend fun assertLocalStateRemoved() {
        assertTrue(dbProvider.pushCommunicationDao.getCommunications().isEmpty())
        val notificationManager = context.getSystemService(NotificationManager::class.java)
        assertTrue(shadowOf(notificationManager).allNotifications.isEmpty())
        // Only the shortcuts of the conversations belong to the session.
        assertEquals(setOf(UNRELATED_SHORTCUT_ID), shortcutIds())
        // The renders end before the files are deleted, so that none of them writes another one.
        assertEquals(listOf(true), imagesAtEndOfRenders)
        assertFalse(imageFolder.exists())
    }

    private class RecordingJobService(private val events: MutableList<String>) : PushNotificationJobService {
        var failSchedule = false

        override fun scheduleUploadPushNotificationDeviceConfigurationToServer() {
            events += "scheduleUpload"
        }

        override suspend fun cancelPendingUploadPushNotificationDeviceConfigurationToServer() {
            events += "cancelUpload"
        }

        override suspend fun scheduleSignOutOnServer(
            serverUrl: String,
            loginName: String,
            authToken: String,
            firebaseToken: String?,
            operationId: String
        ) {
            check(!failSchedule) { "enqueue failed" }
            events += "schedule:$serverUrl|$loginName|$authToken|$firebaseToken|$operationId"
        }

        override suspend fun cancelNotificationActionWork() {
            events += "cancelActions"
        }
    }
}
