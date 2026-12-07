package de.tum.informatics.www1.artemis.native_app.feature.push.session

import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.RetireReason
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionPhase
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushRegistrationCoordinator.Result
import de.tum.informatics.www1.artemis.native_app.feature.push.session.PushRegistrationTestRig.Companion.SERVER
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.Timeout
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PushRegistrationCoordinatorTest {

    /**
     * A broken lock or lifetime shows up as a waiting test, it fails instead of hanging.
     */
    @get:Rule
    val timeout: Timeout = Timeout.seconds(30)

    private val rig = PushRegistrationTestRig(ApplicationProvider.getApplicationContext())

    @After
    fun tearDown() {
        rig.close()
    }

    private suspend fun admitted(login: String, isPushEnabled: Boolean = true): SessionSnapshot {
        rig.configuration.enabled.value = mapOf(SERVER to isPushEnabled)
        return rig.gate.begin(SERVER, rig.jwt(login), persistent = true)
    }

    private suspend fun loginWithRegistration(login: String): Boolean =
        rig.coordinator.startSessionWithRegistration(SERVER, rig.jwt(login), persistent = true)

    private fun registeredLogins(): Map<String, String> =
        rig.server.registrations.mapValues { (_, authToken) -> authToken.substringBefore("@") }

    // Provisional login

    @Test
    fun `a login that requires registration is admitted only after the registration succeeded`() = runBlocking {
        rig.server.uploadGate = CompletableDeferred()

        val login = async { loginWithRegistration("alice") }
        rig.server.uploadEntered.await()

        // Nobody but the coordinator sees the provisional session.
        assertNull(rig.gate.currentSnapshot())
        assertNull(rig.gate.awaitSnapshot())

        rig.server.uploadGate?.complete(Unit)
        assertTrue(login.await())
        assertEquals("alice", rig.gate.currentSnapshot()?.token?.loginName)
        assertNotNull(rig.configuration.aesKey)
        assertEquals(mapOf("token-1" to "alice"), registeredLogins())
    }

    @Test
    fun `a failed registration fails the login and ends the provisional session`() = runBlocking {
        rig.configuration.enabled.value = mapOf(SERVER to true)
        rig.server.failUpload = true

        assertFalse(loginWithRegistration("alice"))

        assertNull(rig.gate.currentSnapshot())
        assertEquals(SessionPhase.LoggedOut, rig.sessionJournalStore.stored.phase)
        assertNull(rig.credentialStore.persistentJwt)
        assertNull(rig.configuration.aesKey)
        // The preference is unchanged by the failure.
        assertTrue(rig.configuration.enabled.value.getValue(SERVER))
        // The outcome of the upload is unknown, the end of the attempt unregisters the token.
        assertEquals(listOf("token-1"), rig.jobs.unsubscribes.map { it.firebaseToken })
    }

    @Test
    fun `a cancelled login never admits its session and unregisters a late registration`() = runBlocking {
        rig.server.uploadGate = CompletableDeferred()

        val login = launch { loginWithRegistration("alice") }
        rig.server.uploadEntered.await()
        login.cancelAndJoin()
        eventually { rig.sessionJournalStore.stored.phase == SessionPhase.LoggedOut }

        // The registration was not cancelled with its caller, its late response must not commit.
        rig.server.uploadGate?.complete(Unit)
        eventually { rig.jobs.unsubscribes.size == 2 }

        assertNull(rig.gate.currentSnapshot())
        assertNull(rig.configuration.aesKey)
        assertEquals(listOf("alice", "alice"), rig.jobs.unsubscribes.map { it.loginName })
        assertEquals(2, rig.tokenJournal.outstanding.getValue(hashFirebaseToken("token-1")).size)
    }

    @Test
    fun `a process death during the provisional registration retires the attempt on the next start`() =
        runBlocking {
            rig.server.uploadGate = CompletableDeferred()
            val login = launch { loginWithRegistration("alice") }
            rig.server.uploadEntered.await()

            rig.restart()
            login.cancel()
            rig.gate.start()

            assertNull(rig.gate.awaitSnapshot())
            assertEquals(SessionPhase.LoggedOut, rig.sessionJournalStore.stored.phase)
            assertNull(rig.credentialStore.persistentJwt)
            assertEquals(listOf("token-1"), rig.jobs.unsubscribes.map { it.firebaseToken })

            // The next login does not reuse the token whose unsubscribe is outstanding.
            rig.server.uploadGate = null
            assertTrue(loginWithRegistration("alice"))
            assertEquals("token-2", rig.server.uploads.last().second)
        }

    @Test
    fun `logins without required registration do not register`() = runBlocking {
        val snapshot = admitted("alice", isPushEnabled = false)

        assertEquals(Result.NOT_ENABLED, rig.coordinator.registerIfEnabled(snapshot))
        assertTrue(rig.server.uploads.isEmpty())
    }

    // Revalidation

    @Test
    fun `a snapshot that became stale is rejected before the upload`() = runBlocking {
        val snapshot = admitted("alice")
        rig.firebase.getTokenGate = CompletableDeferred()

        val registration = async { rig.coordinator.registerIfEnabled(snapshot) }
        rig.firebase.getTokenEntered.await()
        rig.gate.retire(snapshot.token, null, RetireReason.LOGOUT)
        rig.firebase.getTokenGate?.complete(Unit)

        assertEquals(Result.STALE, registration.await())
        assertTrue(rig.server.uploads.isEmpty())
        assertNull(rig.configuration.aesKey)
    }

    @Test
    fun `a stale snapshot is rejected before anything happens`() = runBlocking {
        val snapshot = admitted("alice")
        rig.gate.retire(snapshot.token, null, RetireReason.LOGOUT)

        assertEquals(Result.STALE, rig.coordinator.registerIfEnabled(snapshot))
        assertFalse(rig.coordinator.disable(snapshot))
        assertTrue(rig.server.uploads.isEmpty())
        assertNull(rig.tokenJournal.mutation)
    }

    @Test
    fun `a session that ends while the token is stored unregisters it even if the upload outcome is lost`() =
        runBlocking {
            val snapshot = admitted("alice")
            rig.server.loseResponse = true
            rig.configuration.storeGate = CompletableDeferred()

            val registration = async { rig.coordinator.registerIfEnabled(snapshot) }
            rig.configuration.storeEntered.await()
            val logout = async { rig.gate.retire(snapshot.token, null, RetireReason.LOGOUT) }
            delay(200)
            // The token is stored atomically with the session check, the retirement waits for it.
            assertFalse(logout.isCompleted)

            rig.configuration.storeGate?.complete(Unit)
            logout.await()
            registration.await()

            // The cleanup saw the token, so the registration of the ended session does not survive.
            rig.jobs.unsubscribes.forEach { rig.server.unsubscribeFromNotifications(SERVER, it.authToken, it.firebaseToken) }
            assertTrue(rig.server.registrations.isEmpty())
            assertNull(rig.configuration.aesKey)
        }

    @Test
    fun `a registration with an unknown outcome is not reused`() = runBlocking {
        val snapshot = admitted("alice")
        rig.server.loseResponse = true

        assertEquals(Result.NETWORK_FAILED, rig.coordinator.registerIfEnabled(snapshot))
        assertTrue(hashFirebaseToken("token-1") in rig.tokenJournal.tainted)

        rig.server.loseResponse = false
        assertEquals(Result.REGISTERED, rig.coordinator.registerIfEnabled(snapshot))
        assertEquals(listOf("token-1", "token-2"), rig.server.uploads.map { it.second })
    }

    @Test
    fun `a registration whose session ended during the upload does not commit and is unregistered`() = runBlocking {
        val snapshot = admitted("alice")
        rig.server.uploadGate = CompletableDeferred()

        val registration = async { rig.coordinator.registerIfEnabled(snapshot) }
        rig.server.uploadEntered.await()
        rig.gate.retire(snapshot.token, null, RetireReason.LOGOUT)
        rig.server.uploadGate?.complete(Unit)

        assertEquals(Result.STALE, registration.await())
        assertNull(rig.configuration.aesKey)
        val late = rig.jobs.unsubscribes.last()
        assertEquals("alice" to "token-1", late.loginName to late.firebaseToken)
        assertTrue(late.operationId in rig.tokenJournal.outstanding.getValue(hashFirebaseToken("token-1")))
    }

    // Unsubscribe races and token rotation

    @Test
    fun `a late unsubscribe of A cannot remove the new registration of A because the token was rotated`() =
        runBlocking {
            rig.configuration.enabled.value = mapOf(SERVER to true)
            assertTrue(loginWithRegistration("alice"))
            rig.gate.retire(rig.gate.currentSnapshot()!!.token, null, RetireReason.LOGOUT)

            assertTrue(loginWithRegistration("alice"))

            assertEquals(listOf("token-1", "token-2"), rig.server.uploads.map { it.second })
            assertNull(rig.tokenJournal.mutation)
            // The unsubscribe of the first session arrives after the new registration.
            rig.jobs.unsubscribes.forEach { rig.server.unsubscribeFromNotifications(SERVER, it.authToken, it.firebaseToken) }
            assertEquals(mapOf("token-2" to "alice"), registeredLogins())
        }

    @Test
    fun `B registers while the cleanup of A is delayed and keeps its registration`() = runBlocking {
        rig.configuration.enabled.value = mapOf(SERVER to true)
        assertTrue(loginWithRegistration("alice"))
        val alice = rig.gate.currentSnapshot()!!

        rig.jobs.scheduleGate = CompletableDeferred()
        val logout = async { rig.gate.retire(alice.token, null, RetireReason.LOGOUT) }
        rig.jobs.scheduleEntered.await()

        val bob = async { loginWithRegistration("bob") }
        delay(200)
        // B waits for the end of A's retirement before it starts.
        assertEquals(1, rig.server.uploads.size)

        rig.jobs.scheduleGate?.complete(Unit)
        logout.await()
        assertTrue(bob.await())

        assertEquals("token-2", rig.server.uploads.last().second)
        rig.jobs.unsubscribes.forEach { rig.server.unsubscribeFromNotifications(SERVER, it.authToken, it.firebaseToken) }
        assertEquals(mapOf("token-2" to "bob"), registeredLogins())
    }

    @Test
    fun `a token whose unsubscribe was journaled but never enqueued is rotated`() = runBlocking {
        // A process death between the operation id write and the enqueue.
        rig.tokenJournal.recordOutstandingUnsubscribe(hashFirebaseToken("token-1"), "op-1")
        val snapshot = admitted("alice")

        assertEquals(Result.REGISTERED, rig.coordinator.registerIfEnabled(snapshot))

        assertEquals("token-2", rig.server.uploads.single().second)
        assertTrue(rig.events.indexOf("mutation:ROTATE") < rig.events.indexOf("deleteToken:start"))
    }

    @Test
    fun `a tainted token is rotated`() = runBlocking {
        rig.tokenJournal.markTainted(hashFirebaseToken("token-1"))
        val snapshot = admitted("alice")

        assertEquals(Result.REGISTERED, rig.coordinator.registerIfEnabled(snapshot))

        assertEquals("token-2", rig.server.uploads.single().second)
    }

    @Test
    fun `concurrent registrations never overlap`() = runBlocking {
        val snapshot = admitted("alice")
        rig.server.uploadGate = CompletableDeferred()

        val first = async { rig.coordinator.registerIfEnabled(snapshot) }
        val second = async { rig.coordinator.registerIfEnabled(snapshot) }
        rig.server.uploadEntered.await()
        delay(200)
        rig.server.uploadGate?.complete(Unit)

        assertEquals(Result.REGISTERED, first.await())
        assertEquals(Result.REGISTERED, second.await())
        assertEquals(2, rig.server.uploads.size)
        assertEquals(1, rig.server.maxInFlight)
    }

    // Lifetime of firebase mutations

    @Test
    fun `a cancelled caller keeps the lock until firebase finished deleting the token`() = runBlocking {
        rig.tokenJournal.markTainted(hashFirebaseToken("token-1"))
        val snapshot = admitted("alice")
        rig.firebase.deleteTokenGate = CompletableDeferred()

        val caller = launch { rig.coordinator.registerIfEnabled(snapshot) }
        rig.firebase.deleteTokenEntered.await()
        caller.cancelAndJoin()

        val optOut = async { rig.coordinator.disable(snapshot) }
        delay(200)
        assertFalse(optOut.isCompleted)
        assertFalse("pref:false" in rig.events)

        rig.firebase.deleteTokenGate?.complete(Unit)
        assertTrue(optOut.await())

        // The rotation of the cancelled caller ran to its end before the opt-out started.
        val events = rig.events.toList()
        assertTrue(events.indexOf("deleteToken:done") < events.indexOf("mutation:OPT_OUT"))
        assertEquals("token-2", rig.server.uploads.single().second)
        assertNull(rig.tokenJournal.mutation)
    }

    @Test
    fun `an interrupted rotation is finished before the next registration`() = runBlocking {
        rig.tokenJournal.writeTokenMutation(
            TokenMutation(TokenMutation.Type.ROTATE, hashFirebaseToken("token-1"), null, null, "op-1")
        )
        val snapshot = admitted("alice")

        assertEquals(Result.REGISTERED, rig.coordinator.registerIfEnabled(snapshot))

        assertTrue("deleteToken:done" in rig.events)
        assertEquals("token-2", rig.server.uploads.single().second)
        assertNull(rig.tokenJournal.mutation)
    }

    @Test
    fun `an interrupted rotation whose token was already replaced only clears its record`() = runBlocking {
        rig.firebase.currentToken = "token-9"
        rig.tokenJournal.writeTokenMutation(
            TokenMutation(TokenMutation.Type.ROTATE, hashFirebaseToken("token-1"), null, null, "op-1")
        )
        val snapshot = admitted("alice")

        assertEquals(Result.REGISTERED, rig.coordinator.registerIfEnabled(snapshot))

        assertFalse("deleteToken:start" in rig.events)
        assertEquals("token-9", rig.server.uploads.single().second)
        assertNull(rig.tokenJournal.mutation)
    }

    @Test
    fun `a process death during a rotation is recovered on the next start`() = runBlocking {
        rig.tokenJournal.markTainted(hashFirebaseToken("token-1"))
        admitted("alice")
        rig.firebase.crashOnDeleteToken = true

        assertFailsWith<SimulatedProcessDeath> {
            rig.coordinator.registerIfEnabled(rig.gate.currentSnapshot()!!)
        }
        assertEquals(TokenMutation.Type.ROTATE, rig.tokenJournal.mutation?.type)

        rig.firebase.crashOnDeleteToken = false
        rig.restart()
        rig.coordinator.recoverOnStartup()
        eventually { rig.tokenJournal.mutation == null }

        assertEquals("token-2", rig.firebase.currentToken)
        assertEquals(Result.REGISTERED, rig.coordinator.registerIfEnabled(rig.gate.awaitSnapshot()!!))
        assertEquals("token-2", rig.server.uploads.single().second)
    }

    // Opt-out

    @Test
    fun `the opt-out is journaled before the preference and before firebase is touched`() = runBlocking {
        rig.configuration.enabled.value = mapOf(SERVER to true)
        assertTrue(loginWithRegistration("alice"))
        rig.events.clear()

        assertTrue(rig.coordinator.disable(rig.gate.currentSnapshot()!!))

        val events = rig.events.toList()
        assertEquals(
            listOf("mutation:OPT_OUT", "pref:false", "deleteToken:start"),
            events.take(3)
        )
        assertTrue(events.indexOf("deleteInstallation") < events.indexOf("unsubscribe:alice:token-1"))
        assertEquals("mutationDone", events.last())
        assertFalse(rig.configuration.enabled.value.getValue(SERVER))
        assertFalse(rig.firebase.isAutoInitEnabled)
        assertNull(rig.configuration.storedFirebaseToken.value)
        val unsubscribe = rig.jobs.unsubscribes.single()
        assertTrue(unsubscribe.operationId in rig.tokenJournal.outstanding.getValue(hashFirebaseToken("token-1")))
    }

    @Test
    fun `an opt-out waits for a running registration and then wins`() = runBlocking {
        val snapshot = admitted("alice")
        rig.server.uploadGate = CompletableDeferred()

        val registration = async { rig.coordinator.registerIfEnabled(snapshot) }
        rig.server.uploadEntered.await()
        val optOut = async { rig.coordinator.disable(snapshot) }
        delay(200)
        assertFalse(optOut.isCompleted)
        assertTrue(rig.configuration.enabled.value.getValue(SERVER))

        rig.server.uploadGate?.complete(Unit)
        assertEquals(Result.REGISTERED, registration.await())
        assertTrue(optOut.await())

        assertFalse(rig.configuration.enabled.value.getValue(SERVER))
        assertEquals(Result.NOT_ENABLED, rig.coordinator.registerIfEnabled(snapshot))
        assertEquals(1, rig.server.uploads.size)
    }

    @Test
    fun `a registration requested during an opt-out does not register`() = runBlocking {
        val snapshot = admitted("alice")
        rig.configuration.storedFirebaseToken.value = "token-1"
        rig.firebase.deleteTokenGate = CompletableDeferred()

        val optOut = async { rig.coordinator.disable(snapshot) }
        rig.firebase.deleteTokenEntered.await()
        val registration = async { rig.coordinator.registerIfEnabled(snapshot) }
        rig.firebase.deleteTokenGate?.complete(Unit)

        assertTrue(optOut.await())
        assertEquals(Result.NOT_ENABLED, registration.await())
        assertTrue(rig.server.uploads.isEmpty())
    }

    @Test
    fun `an opt-out interrupted by a process death is finished before any registration`() = runBlocking {
        rig.configuration.enabled.value = mapOf(SERVER to true)
        assertTrue(loginWithRegistration("alice"))
        rig.firebase.crashOnDeleteToken = true

        assertFailsWith<SimulatedProcessDeath> { rig.coordinator.disable(rig.gate.currentSnapshot()!!) }

        rig.firebase.crashOnDeleteToken = false
        rig.restart()
        val restored = assertNotNull(rig.gate.awaitSnapshot())

        // The restore path (upload work) can never undo the opt-out.
        assertEquals(Result.NOT_ENABLED, rig.coordinator.registerIfEnabled(restored))
        assertFalse(rig.configuration.enabled.value.getValue(SERVER))
        assertTrue("deleteInstallation" in rig.events)
        assertNull(rig.configuration.storedFirebaseToken.value)
        assertEquals("token-1", rig.jobs.unsubscribes.single().firebaseToken)
        assertNull(rig.tokenJournal.mutation)
        assertEquals(1, rig.server.uploads.size)
    }

    @Test
    fun `an opt-out recorded before its preference write still ends disabled`() = runBlocking {
        // A process death right after the record was written.
        rig.configuration.storedFirebaseToken.value = "token-1"
        rig.tokenJournal.writeTokenMutation(
            TokenMutation(TokenMutation.Type.OPT_OUT, hashFirebaseToken("token-1"), SERVER, "alice", "op-1")
        )
        val snapshot = admitted("alice", isPushEnabled = true)

        assertEquals(Result.NOT_ENABLED, rig.coordinator.registerIfEnabled(snapshot))

        assertFalse(rig.configuration.enabled.value.getValue(SERVER))
        assertEquals("op-1", rig.jobs.unsubscribes.single().operationId)
        assertTrue(rig.server.uploads.isEmpty())
    }

    @Test
    fun `startup recovery finishes an opt-out without credentials and does not unsubscribe`() = runBlocking {
        rig.configuration.enabled.value = mapOf(SERVER to true)
        rig.configuration.storedFirebaseToken.value = "token-1"
        rig.tokenJournal.writeTokenMutation(
            TokenMutation(TokenMutation.Type.OPT_OUT, hashFirebaseToken("token-1"), SERVER, "alice", "op-1")
        )

        rig.coordinator.recoverOnStartup()
        eventually { rig.tokenJournal.mutation == null }

        assertFalse(rig.configuration.enabled.value.getValue(SERVER))
        assertTrue("deleteInstallation" in rig.events)
        assertTrue(rig.jobs.unsubscribes.isEmpty())
        // Its registration may survive on the server, the token is never reused.
        assertTrue(hashFirebaseToken("token-1") in rig.tokenJournal.tainted)
    }

    @Test
    fun `startup recovery of an opt-out waits for the restored session and unsubscribes with it`() = runBlocking {
        admitted("alice")
        rig.configuration.storedFirebaseToken.value = "token-1"
        rig.tokenJournal.writeTokenMutation(
            TokenMutation(TokenMutation.Type.OPT_OUT, hashFirebaseToken("token-1"), SERVER, "alice", "op-1")
        )
        rig.restart()

        // Runs before the gate of the new process has restored the session.
        rig.coordinator.recoverOnStartup()
        eventually { rig.tokenJournal.mutation == null }

        val unsubscribe = rig.jobs.unsubscribes.single()
        assertEquals("alice" to "op-1", unsubscribe.loginName to unsubscribe.operationId)
        assertFalse(hashFirebaseToken("token-1") in rig.tokenJournal.tainted)
    }

    @Test
    fun `an opt-out is never unregistered with the credentials of another user`() = runBlocking {
        rig.configuration.storedFirebaseToken.value = "token-1"
        rig.tokenJournal.writeTokenMutation(
            TokenMutation(TokenMutation.Type.OPT_OUT, hashFirebaseToken("token-1"), SERVER, "bob", "op-1")
        )
        val alice = admitted("alice")

        assertEquals(Result.NOT_ENABLED, rig.coordinator.registerIfEnabled(alice))

        assertTrue(rig.jobs.unsubscribes.isEmpty())
        assertTrue(hashFirebaseToken("token-1") in rig.tokenJournal.tainted)
        assertNull(rig.tokenJournal.mutation)
    }

    @Test
    fun `a mutation that cannot be finished blocks registrations`() = runBlocking {
        rig.configuration.storedFirebaseToken.value = "token-1"
        rig.tokenJournal.writeTokenMutation(
            TokenMutation(TokenMutation.Type.OPT_OUT, hashFirebaseToken("token-1"), SERVER, "alice", "op-1")
        )
        rig.firebase.failDeleteToken = true
        val snapshot = admitted("alice")

        assertEquals(Result.FIREBASE_FAILED, rig.coordinator.registerIfEnabled(snapshot))
        assertTrue(rig.server.uploads.isEmpty())
        assertEquals(TokenMutation.Type.OPT_OUT, rig.tokenJournal.mutation?.type)
    }

    // Settings and restore

    @Test
    fun `enabling registers and stores the preference only on success`() = runBlocking {
        val snapshot = admitted("alice", isPushEnabled = false)
        rig.server.failUpload = true

        assertEquals(Result.NETWORK_FAILED, rig.coordinator.enable(snapshot))
        assertFalse(rig.configuration.getArePushNotificationsEnabledFlow(SERVER).first())
        assertFalse(rig.firebase.isAutoInitEnabled)

        rig.server.failUpload = false
        assertEquals(Result.REGISTERED, rig.coordinator.enable(snapshot))
        assertTrue(rig.configuration.getArePushNotificationsEnabledFlow(SERVER).first())
        assertTrue(rig.firebase.isAutoInitEnabled)
    }

    @Test
    fun `a session restored by the upgrade requests a registration only if push is enabled for its server`() =
        runBlocking {
            for (isEnabled in listOf(true, false)) {
                rig.jobs.uploadRequests = 0
                rig.configuration.enabled.value = mapOf(SERVER to isEnabled)

                rig.coordinator.onRestoredAfterBootstrap(SessionSnapshot(SessionToken(SERVER, "alice", 1), 1, "jwt"))

                assertEquals(if (isEnabled) 1 else 0, rig.jobs.uploadRequests)
            }
        }
}
