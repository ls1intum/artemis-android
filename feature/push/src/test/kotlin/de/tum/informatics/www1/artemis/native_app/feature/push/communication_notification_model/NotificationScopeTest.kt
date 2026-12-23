package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.service.notification.StatusBarNotification
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.test.core.app.ApplicationProvider
import coil3.request.ErrorResult
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService.AuthenticationData
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CommunicationArtemisNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationStatus
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.CommunicationNotificationManagerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.NotificationScopeStore
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.NotificationScopeTrackerImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.ShortcutPublisher
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import de.tum.informatics.www1.artemis.native_app.feature.push.unsubscribeFromNotifications
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * The notifications and shortcuts of an account must not outlive its login session, and nothing of an old account is
 * published after a logout, an expiry or a switch of the server. Course 3.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NotificationScopeTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val databaseProvider = PushCommunicationTestDatabaseProvider(context)
    private val dao = databaseProvider.pushCommunicationDao

    /**
     * While set, a deletion completes and then waits, also when its caller is cancelled in the meantime.
     */
    @Volatile
    private var deletionGate: DeletionGate? = null

    private class DeletionGate {
        val reached = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
    }

    private val gatedDatabaseProvider = object : PushCommunicationDatabaseProvider {
        override val database = databaseProvider.database
        override val pushCommunicationDao: PushCommunicationDao = object : PushCommunicationDao by dao {
            override suspend fun deleteCommunication(kind: PushCommunicationKind, parentId: Long) {
                dao.deleteCommunication(kind, parentId)
                deletionGate?.let { gate ->
                    gate.reached.complete(Unit)
                    withContext(NonCancellable) { gate.release.await() }
                }
            }
        }
    }

    private val authentication = MutableStateFlow<AuthenticationData>(AuthenticationData.LoggedIn("token1", "ge12abc"))
    private val serverUrl = MutableStateFlow("https://artemis.example.com/")

    private val accountService: AccountService = mockk {
        every { authenticationData } returns authentication
    }

    private val serverConfigurationService: ServerConfigurationService = mockk {
        every { serverUrl } returns this@NotificationScopeTest.serverUrl
    }

    /**
     * Like the real service, the cached account is only read once someone is logged in, until then the call waits.
     */
    private val accountDataService: AccountDataService = mockk {
        coEvery { getCachedAccountData() } coAnswers {
            authentication.first { it is AuthenticationData.LoggedIn }
            Account(id = 5L, name = "Markus Paulsen", username = "ge12abc")
        }
    }

    private val artemisImageProvider: ArtemisImageProvider = mockk {
        coEvery { loadArtemisImage(any(), any()) } returns mockk<ErrorResult>(relaxed = true)
    }

    private val publisher = FakeShortcutPublisher()

    private val scopeStore = NotificationScopeStore(context)

    private val pendingConversationShares = PendingConversationShares()

    private val manager = createManager()

    private fun createManager() = CommunicationNotificationManagerImpl(
        context = context,
        dbProvider = gatedDatabaseProvider,
        artemisImageProvider = artemisImageProvider,
        accountDataService = accountDataService,
        accountService = accountService,
        serverConfigurationService = serverConfigurationService,
        shortcutPublisher = publisher,
        scopeStore = scopeStore,
        pendingConversationShares = pendingConversationShares
    )

    private val trackerJob = Job()

    private val scopeA = notificationAccountScope("ge12abc", "https://artemis.example.com/")

    private val scopeB = notificationAccountScope("ab34cde", "https://artemis.example.com/")

    @After
    fun tearDown() {
        trackerJob.cancel()
        databaseProvider.database.close()
    }

    @Test
    fun `logout removes shortcuts, notifications and stored communications`() = runTest {
        manager.popNotification(post(postId = 51))
        assertEquals(1, shownCommunications().size)
        assertEquals(1, publisher.pushed.size)
        pendingConversationShares.add(PendingConversationShares.Key("artemis.example.com", 3, 11), "Shared", "https://artemis.example.com/", "ge12abc", "session")
        val jobService: PushNotificationJobService = mockk {
            coEvery { scheduleUnsubscribeFromNotifications("firebase") } coAnswers {
                // The local cleanup comes first, the unsubscription may never run, e.g. without network.
                assertCleared()
            }
        }

        unsubscribeFromNotifications(manager, configurationService(firebaseToken = "firebase"), jobService)

        assertCleared()
        // Text shared to a conversation of the account is dropped as well.
        assertEquals(emptyMap(), pendingConversationShares.state.value.entries)
        coVerify(exactly = 1) { jobService.scheduleUnsubscribeFromNotifications("firebase") }
    }

    @Test
    fun `logout without a firebase token still cleans up`() = runTest {
        manager.popNotification(post(postId = 51))
        assertEquals(1, shownCommunications().size)
        val jobService: PushNotificationJobService = mockk()

        unsubscribeFromNotifications(manager, configurationService(firebaseToken = null), jobService)

        assertCleared()
        coVerify(exactly = 0) { jobService.scheduleUnsubscribeFromNotifications(any()) }
    }

    @Test
    fun `a push between cleanup and the authentication change is dropped`() = runTest {
        manager.clearForLogout()

        manager.popNotification(post(postId = 51))

        assertNothingOfTheAccount()
    }

    @Test
    fun `a reconcile while the closed session is still signed in keeps it closed`() = runTest {
        manager.clearForLogout()

        manager.reconcileScope()
        manager.popNotification(post(postId = 51))

        assertNothingOfTheAccount()
    }

    @Test
    fun `logging in again with the same account reopens the scope through the tracker`() = runTest {
        startTracker()
        manager.clearForLogout()

        // The logout and the new login happen before the tracker collects, it only sees the new session.
        authentication.value = AuthenticationData.NotLoggedIn
        authentication.value = AuthenticationData.LoggedIn("token2", "ge12abc")
        settle()

        assertEquals(scopeA, scopeStore.activeScope)
        assertNull(scopeStore.closedSession)
        manager.popNotification(post(postId = 51))
        assertEquals(1, shownCommunications().size)
    }

    @Test
    fun `a notification built during logout is not published afterwards`() = runBlocking {
        val pop = slowPop()
        try {
            pop.loading.await()
            withTimeout(5_000) { manager.clearForLogout() }
        } finally {
            pop.release()
        }

        assertNothingOfTheAccount()
    }

    @Test
    fun `a server switch mid-build drops the notification`() = runBlocking {
        val pop = slowPop()
        try {
            pop.loading.await()
            serverUrl.value = "https://other.example.com/"
        } finally {
            pop.release()
        }

        assertEquals(emptyList(), shownCommunications())
        assertEquals(emptyList(), publisher.pushed)
    }

    @Test
    fun `a new-scope push reconciles old storage first`() = runTest {
        manager.popNotification(post(postId = 51))
        val old = dao.getCommunication(PushCommunicationKind.CONVERSATION, 11)

        authentication.value = AuthenticationData.LoggedIn("token2", "ab34cde")
        manager.popNotification(post(postId = 61, channelId = 12))

        assertNull(dao.findCommunication(PushCommunicationKind.CONVERSATION, 11))
        assertTrue(shownCommunications().none { it.id == old.notificationId })
        assertEquals(emptyList(), shortcutsOf(scopeA))
        val new = dao.getCommunication(PushCommunicationKind.CONVERSATION, 12)
        val shown = shownCommunications().single()
        assertEquals(new.notificationId, shown.id)
        assertEquals("conversation-$scopeB-3-12", shown.notification.shortcutId)
        assertEquals(listOf("conversation-$scopeB-3-12"), shortcutsOf(scopeB))
        assertEquals(scopeB, scopeStore.activeScope)
    }

    @Test
    fun `a late reconcile does not clear the active scope`() = runTest {
        manager.popNotification(post(postId = 51))

        manager.reconcileScope()

        assertEquals(1, shownCommunications().size)
        assertEquals(listOf("conversation-$scopeA-3-11"), shortcutsOf(scopeA))
        assertEquals(scopeA, scopeStore.activeScope)
    }

    @Test
    fun `a process restart without logout keeps the persisted scope`() = runTest {
        manager.popNotification(post(postId = 51))
        assertEquals(scopeA, scopeStore.activeScope)

        // A login without "remember me" or a token close to its expiry is gone after the process ends.
        authentication.value = AuthenticationData.NotLoggedIn
        startTracker()
        settle()

        assertEquals(1, shownCommunications().size)
        assertEquals(1, dao.getCommunications().size)
        assertEquals(listOf("conversation-$scopeA-3-11"), shortcutsOf(scopeA))
        assertEquals(scopeA, scopeStore.activeScope)

        manager.popNotification(post(postId = 61, channelId = 12))

        val new = dao.getCommunication(PushCommunicationKind.CONVERSATION, 12)
        val shown = shownCommunications().single { it.id == new.notificationId }
        assertEquals("conversation-$scopeA-3-12", shown.notification.shortcutId)
        assertEquals(2, shownCommunications().size)
    }

    @Test
    fun `after a logout a push while logged out is dropped`() = runTest {
        manager.popNotification(post(postId = 51))
        manager.clearForLogout()
        authentication.value = AuthenticationData.NotLoggedIn
        publisher.pushed.clear()

        manager.popNotification(post(postId = 61, channelId = 12))

        assertNothingOfTheAccount()
    }

    @Test
    fun `nothing is shown without a persisted scope and a signed-in account`() = runTest {
        authentication.value = AuthenticationData.NotLoggedIn

        manager.popNotification(post(postId = 51))

        assertNothingOfTheAccount()
    }

    @Test
    fun `signing in as another account after a restart clears the persisted scope`() = runTest {
        manager.popNotification(post(postId = 51))
        authentication.value = AuthenticationData.NotLoggedIn
        startTracker()
        settle()

        authentication.value = AuthenticationData.LoggedIn("token2", "ab34cde")
        settle()

        assertCleared()
        assertEquals(notificationAccountScope("ab34cde", "https://artemis.example.com/"), scopeStore.activeScope)
    }

    @Test
    fun `an expired login keeps the notifications of the account`() = runTest {
        startTracker()
        settle()
        manager.popNotification(post(postId = 51))

        authentication.value = AuthenticationData.NotLoggedIn
        settle()

        assertEquals(1, shownCommunications().size)
        assertEquals(listOf("conversation-$scopeA-3-11"), shortcutsOf(scopeA))
        assertEquals(scopeA, scopeStore.activeScope)
    }

    @Test
    fun `a failing reconcile does not stop the tracker`() = runTest {
        manager.popNotification(post(postId = 51))
        var calls = 0
        val failingFirst = object : CommunicationNotificationManager by manager {
            override suspend fun reconcileScope() {
                calls++
                if (calls == 1) throw IllegalStateException("unexpected")
                manager.reconcileScope()
            }
        }

        startTracker(failingFirst)
        settle()
        authentication.value = AuthenticationData.LoggedIn("token2", "ab34cde")
        settle()

        // Account B is adopted without any push of it.
        assertCleared()
        assertEquals(notificationAccountScope("ab34cde", "https://artemis.example.com/"), scopeStore.activeScope)
    }

    @Test
    fun `a failing account flow does not crash the application`() = runTest {
        val failingAccountService: AccountService = mockk {
            every { authenticationData } returns flow { throw IllegalStateException("unexpected") }
        }

        startTracker(accountService = failingAccountService)
        settle()

        // The initial reconcile ran, the failure of the flow afterwards only ended the tracking.
        assertEquals(scopeA, scopeStore.activeScope)
    }

    @Test
    fun `the logout cleanup does not block the main thread`() = runTest {
        manager.popNotification(post(postId = 51))
        publisher.removalsOnMainThread.clear()
        assertTrue(Looper.getMainLooper().isCurrentThread)

        manager.clearForLogout()

        assertEquals(listOf(false), publisher.removalsOnMainThread)
    }

    @Test
    fun `a push while logged out does not wait for the account`() = runBlocking {
        manager.popNotification(post(postId = 51))
        authentication.value = AuthenticationData.NotLoggedIn

        withTimeout(5_000) { manager.popNotification(post(postId = 61, channelId = 12)) }

        assertEquals(2, shownCommunications().size)
        withTimeout(5_000) { manager.clearForLogout() }
        assertEquals(emptyList(), dao.getCommunications())
        assertEquals(emptyList(), allNotifications())
    }

    @Test
    fun `a push received before an account switch is dropped`() = runTest {
        manager.popNotification(post(postId = 51))
        // The push of account A arrives and waits, e.g. for its decryption.
        val receivedScope = manager.receptionScope()
        manager.clearForLogout()
        authentication.value = AuthenticationData.LoggedIn("token2", "ab34cde")
        publisher.pushed.clear()

        manager.popNotification(post(postId = 61, channelId = 12), receivedScope)

        assertEquals(emptyList(), dao.getCommunications())
        assertEquals(emptyList(), allNotifications())
        assertEquals(emptyList(), publisher.pushed)
    }

    @Test
    fun `an authentication change during a cleanup does not skip the cancellation of the notifications`() = runTest {
        manager.popNotification(post(postId = 51))
        startTracker()
        settle()
        val gate = DeletionGate()
        deletionGate = gate

        authentication.value = AuthenticationData.LoggedIn("token2", "ab34cde")
        while (!gate.reached.isCompleted) settle()
        // The deletion of A is committed when the next change arrives.
        authentication.value = AuthenticationData.LoggedIn("token3", "cd56efg")
        settle()
        deletionGate = null
        gate.release.complete(Unit)
        settle()

        assertEquals(emptyList(), dao.getCommunications())
        assertEquals(emptyList(), allNotifications())
        assertEquals(notificationAccountScope("cd56efg", "https://artemis.example.com/"), scopeStore.activeScope)
    }

    @Test
    fun `a failed removal of the shortcuts is retried, also after a restart`() = runTest {
        manager.popNotification(post(postId = 51))
        publisher.removalFailures = 1

        manager.clearForLogout()

        assertEquals(listOf("conversation-$scopeA-3-11"), shortcutsOf(scopeA))
        assertEquals(setOf(scopeA), scopeStore.obsoleteScopes)

        // The process ends, the next one retries on its first reconciliation.
        createManager().reconcileScope()

        assertEquals(emptyList(), shortcutsOf(scopeA))
        assertEquals(emptySet(), scopeStore.obsoleteScopes)
    }

    @Test
    fun `a retried removal keeps the shortcuts of the new account`() = runTest {
        manager.popNotification(post(postId = 51))
        publisher.removalFailures = 1
        authentication.value = AuthenticationData.LoggedIn("token2", "ab34cde")

        manager.popNotification(post(postId = 61, channelId = 12))

        assertEquals(listOf("conversation-$scopeA-3-11"), shortcutsOf(scopeA))
        assertEquals(listOf("conversation-$scopeB-3-12"), shortcutsOf(scopeB))

        manager.popNotification(post(postId = 71, channelId = 13))

        assertEquals(emptyList(), shortcutsOf(scopeA))
        assertEquals(listOf("conversation-$scopeB-3-12", "conversation-$scopeB-3-13"), shortcutsOf(scopeB))
        assertEquals(emptySet(), scopeStore.obsoleteScopes)
    }

    @Test
    fun `logging in again after a failed removal keeps the shortcuts published afterwards`() = runTest {
        manager.popNotification(post(postId = 51))
        publisher.removalFailures = 1
        manager.clearForLogout()

        authentication.value = AuthenticationData.LoggedIn("token2", "ge12abc")
        manager.popNotification(post(postId = 61, channelId = 12))

        // The retry removed the shortcuts from before the logout, as the logout cleanup would have.
        assertEquals(listOf("conversation-$scopeA-3-12"), shortcutsOf(scopeA))
        assertEquals(emptySet(), scopeStore.obsoleteScopes)

        // Another account whose removal is still pending, and fails once more.
        val scopeC = notificationAccountScope("cd56efg", "https://artemis.example.com/")
        publisher.push(
            ShortcutInfoCompat.Builder(context, "conversation-$scopeC-3-11")
                .setShortLabel("C")
                .setIntent(Intent(Intent.ACTION_VIEW))
                .build()
        )
        scopeStore.obsoleteScopes = setOf(scopeC)
        publisher.removalFailures = 1

        manager.popNotification(post(postId = 71, channelId = 13))

        assertEquals(listOf("conversation-$scopeC-3-11"), shortcutsOf(scopeC))

        manager.popNotification(post(postId = 72, channelId = 13))

        assertEquals(emptyList(), shortcutsOf(scopeC))
        assertEquals(listOf("conversation-$scopeA-3-12", "conversation-$scopeA-3-13"), shortcutsOf(scopeA))
        assertEquals(emptySet(), scopeStore.obsoleteScopes)
    }

    @Test
    fun `an account adopted again is taken off the obsolete list, so a later retry keeps its new shortcuts`() = runTest {
        manager.popNotification(post(postId = 51))
        // The removal at the logout, its retry at the next login and any removal during the adoption fail.
        publisher.removalFailures = 3
        manager.clearForLogout()

        authentication.value = AuthenticationData.LoggedIn("token2", "ge12abc")
        manager.popNotification(post(postId = 61, channelId = 12))

        assertEquals(emptySet(), scopeStore.obsoleteScopes)

        // A later retry, the system accepts removals again.
        publisher.removalFailures = 0
        manager.reconcileScope()
        manager.popNotification(post(postId = 62, channelId = 12))

        assertEquals(listOf("conversation-$scopeA-3-11", "conversation-$scopeA-3-12"), shortcutsOf(scopeA))
    }

    private fun TestScope.startTracker(
        manager: CommunicationNotificationManager = this@NotificationScopeTest.manager,
        accountService: AccountService = this@NotificationScopeTest.accountService
    ) {
        NotificationScopeTrackerImpl(
            manager = manager,
            accountService = accountService,
            serverConfigurationService = serverConfigurationService,
            scope = CoroutineScope(trackerJob + StandardTestDispatcher(testScheduler))
        ).start()
    }

    /**
     * Room runs its transactions on its own threads, the tracker continues on the test dispatcher afterwards.
     */
    private suspend fun TestScope.settle() {
        repeat(20) {
            advanceUntilIdle()
            Thread.sleep(10)
        }
        advanceUntilIdle()
    }

    private class SlowPop(
        val loading: CompletableDeferred<Unit>,
        private val gate: CompletableDeferred<Unit>,
        private val job: Job
    ) {
        suspend fun release() {
            gate.complete(Unit)
            withTimeout(5_000) { job.join() }
        }
    }

    /**
     * A push whose profile image loads until released, so that the notification is built across other changes.
     */
    private suspend fun CoroutineScope.slowPop(): SlowPop {
        val loading = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        coEvery { artemisImageProvider.loadArtemisImage(any(), "/images/slow.png") } coAnswers {
            loading.complete(Unit)
            gate.await()
            mockk<ErrorResult>(relaxed = true)
        }
        val job = launch(Dispatchers.IO) {
            manager.popNotification(post(postId = 51, authorImageUrl = "/images/slow.png"))
        }
        withTimeout(5_000) { loading.await() }
        return SlowPop(loading, gate, job)
    }

    private fun configurationService(firebaseToken: String?): PushNotificationConfigurationService = mockk {
        every { this@mockk.firebaseToken } returns flowOf(firebaseToken)
    }

    private suspend fun assertCleared() {
        assertEquals(emptyList(), dao.getCommunications())
        assertEquals(emptyList(), allNotifications())
        assertEquals(emptyList(), shortcutsOf(scopeA))
    }

    /**
     * The ids of the shortcuts of the account that the system keeps, in the order of their publication.
     */
    private fun shortcutsOf(scope: String): List<String> =
        publisher.stored.filter { id -> id.startsWith("conversation-$scope-") }

    private suspend fun assertNothingOfTheAccount() {
        assertEquals(emptyList(), dao.getCommunications())
        assertEquals(emptyList(), allNotifications())
        assertEquals(emptyList(), publisher.pushed)
    }

    /**
     * The notifications of the communications and the summaries of their courses.
     */
    private fun allNotifications(): List<StatusBarNotification> =
        context.getSystemService(NotificationManager::class.java).activeNotifications.toList()

    private fun shownCommunications(): List<StatusBarNotification> = allNotifications().filter { it.tag == null }

    /**
     * Keeps the shortcuts like the system: a published shortcut stays until it is removed.
     */
    private class FakeShortcutPublisher : ShortcutPublisher {
        /**
         * Every published shortcut, also those removed afterwards.
         */
        val pushed: MutableList<ShortcutInfoCompat> = Collections.synchronizedList(mutableListOf())

        /**
         * The ids of the shortcuts that the system keeps, in the order of their first publication.
         */
        val stored: MutableSet<String> = Collections.synchronizedSet(linkedSetOf())

        /**
         * The number of the next removals by prefix that the system rejects.
         */
        @Volatile
        var removalFailures = 0

        /**
         * Whether each removal by prefix ran on the main thread, the logout is started from it.
         */
        val removalsOnMainThread: MutableList<Boolean> = Collections.synchronizedList(mutableListOf())

        override fun push(shortcut: ShortcutInfoCompat): Boolean {
            pushed += shortcut
            stored += shortcut.id
            return true
        }

        override fun find(id: String): ShortcutInfoCompat? =
            if (id in stored) pushed.lastOrNull { it.id == id } else null

        override fun remove(ids: List<String>) {
            stored -= ids.toSet()
        }

        override fun removeWithPrefix(prefix: String) {
            removalsOnMainThread += Looper.getMainLooper().isCurrentThread
            if (removalFailures > 0) {
                removalFailures--
                throw IllegalStateException("The user is locked")
            }
            synchronized(stored) { stored.removeAll { id -> id.startsWith(prefix) } }
        }
    }

    private fun post(
        postId: Long,
        channelId: Long = 11,
        authorImageUrl: String? = null
    ) = CommunicationArtemisNotification(
        courseNotificationDTO = CourseNotificationDTO(
            notificationType = StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION,
            notificationId = postId,
            courseId = 3,
            creationDate = Clock.System.now(),
            category = NotificationCategory.COMMUNICATION,
            parameters = CourseNotificationParameters(
                courseTitle = "Test Course",
                postMarkdownContent = "text",
                channelName = "random",
                channelType = "channel",
                postId = postId,
                authorId = 6L,
                authorName = "Other Person",
                authorImageUrl = authorImageUrl,
                channelId = channelId,
                postAuthorName = "Other Person"
            ),
            status = NotificationStatus.UNSEEN
        ),
        version = 1
    )
}
