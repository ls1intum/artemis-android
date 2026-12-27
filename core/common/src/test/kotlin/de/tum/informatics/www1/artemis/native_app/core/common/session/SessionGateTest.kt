package de.tum.informatics.www1.artemis.native_app.core.common.session

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class SessionGateTest {

    private companion object {
        private const val SERVER_A = "https://a.example/"
        private const val SERVER_B = "https://b.example/"
        private const val START_MILLIS = 1_800_000_000_000L
    }

    private val events = mutableListOf<String>()
    private val journalStore = FakeJournalStore()
    private var credentialStore = FakeCredentialStore()
    private val firstCleanup = FakeCleanup("first", 1, events) { credentialStore }
    private val secondCleanup = FakeCleanup("second", 2, events) { credentialStore }
    private val restoreHook = RecordingRestoreHook()

    // Registered out of order: the gate sorts them.
    private val environment = FakeEnvironment(SERVER_A, listOf(secondCleanup, firstCleanup), listOf(restoreHook))

    /**
     * Moves the gate's clock without running its timers, to check the synchronous validity rules.
     */
    private var clockOffset: Duration = Duration.ZERO

    private fun TestScope.now(): Instant =
        Instant.fromEpochMilliseconds(START_MILLIS + testScheduler.currentTime) + clockOffset

    private fun TestScope.jwt(login: String, validFor: Duration = 30.days, variant: Int = 0): String =
        testJwt(login, now() + validFor, variant)

    private fun TestScope.newGate(provisionalTimeout: Duration = 2.minutes): SessionGate {
        val testScope = this
        return SessionGate(
            journalStore = journalStore,
            credentialStore = credentialStore,
            environment = environment,
            // Like the app scope: a failed transition must not cancel the gate's other work.
            scope = CoroutineScope(backgroundScope.coroutineContext + SupervisorJob(backgroundScope.coroutineContext[Job])),
            clock = object : Clock {
                override fun now(): Instant = testScope.now()
            },
            provisionalTimeout = provisionalTimeout
        )
    }

    /**
     * The next start after a process death: the journal and the persistent credentials survive.
     */
    private fun TestScope.restartedGate(): SessionGate {
        credentialStore = credentialStore.afterProcessDeath()
        return newGate()
    }

    private suspend fun SessionGate.isLoggedOut(): Boolean = sessions.first() == null

    @Test
    fun `begin admits the session and publishes coherent credentials`() = runTest {
        val gate = newGate()
        val jwt = jwt("alice")

        val snapshot = gate.begin(SERVER_A, jwt, persistent = true)

        assertEquals(SessionToken(SERVER_A, "alice", 1), snapshot.token)
        assertEquals(snapshot, gate.sessions.first())
        assertEquals(snapshot, gate.awaitSnapshot())
        assertEquals(jwt, credentialStore.persistentJwt)
        assertEquals(SessionPhase.Ready(snapshot.token, snapshot.revision, persistent = true), journalStore.stored.phase)
        assertTrue(gate.readiness.value)
    }

    @Test
    fun `begin of another identity retires the active session first`() = runTest {
        val gate = newGate()
        val jwtA = jwt("alice")
        val a = gate.begin(SERVER_A, jwtA, persistent = true)

        val b = gate.begin(SERVER_A, jwt("bob"), persistent = true)

        // A was cleaned up with its own credentials, after they were removed and before B's were written.
        assertEquals(listOf(FakeCleanup.Call(a.token, jwtA, null)), firstCleanup.calls)
        assertEquals(listOf("cleanup:first:alice", "cleanup:second:alice"), events.filter { it.startsWith("cleanup") })
        assertEquals(a.token.generation + 1, b.token.generation)
        assertNull(gate.commitIfCurrent(a.token) { "A" })
        assertEquals("B", gate.commitIfCurrent(b.token) { "B" })
        assertEquals(b, gate.sessions.first())
    }

    @Test
    fun `a refresh of the same identity keeps the generation and increases the revision`() = runTest {
        val gate = newGate()
        val first = gate.begin(SERVER_A, jwt("alice", variant = 1), persistent = true)
        val refreshed = gate.begin(SERVER_A, jwt("alice", variant = 2), persistent = true)

        assertEquals(first.token, refreshed.token)
        assertEquals(first.revision + 1, refreshed.revision)
        assertTrue(firstCleanup.calls.isEmpty())
        assertNull(gate.commitIfCurrent(first.token, first.revision) { "old revision" })
        assertEquals("token", gate.commitIfCurrent(first.token) { "token" })
        assertEquals(refreshed, gate.awaitSnapshot())
    }

    @Test
    fun `an interrupted begin is never admitted on the next start`() = runTest {
        // Crash before the journal write of the start, before the credential write, and before the journal write
        // that admits the session.
        for (crashPoint in 0..2) {
            journalStore.stored = SessionJournal(bootstrapped = true)
            credentialStore = FakeCredentialStore()
            firstCleanup.calls.clear()
            val gate = newGate()
            gate.awaitSnapshot()

            when (crashPoint) {
                0 -> journalStore.crashBeforeWrite = { it.phase is SessionPhase.Starting }
                1 -> credentialStore.crashOnWrite = true
                2 -> journalStore.crashBeforeWrite = { it.phase is SessionPhase.Ready }
            }
            val jwt = jwt("alice")
            assertFailsWith<SimulatedCrash> { gate.begin(SERVER_A, jwt, persistent = true) }
            journalStore.crashBeforeWrite = { false }

            val restarted = restartedGate()
            assertTrue(restarted.isLoggedOut(), "crash point $crashPoint")
            assertNull(credentialStore.read(), "crash point $crashPoint")
            assertEquals(SessionPhase.LoggedOut, journalStore.stored.phase, "crash point $crashPoint")
            val expectedCleanupToken = if (crashPoint == 2) jwt else null
            when (crashPoint) {
                0 -> assertTrue(firstCleanup.calls.isEmpty())
                else -> assertEquals(expectedCleanupToken, firstCleanup.calls.single().authToken)
            }
        }
    }

    @Test
    fun `an interrupted refresh with written credentials is admitted with the new revision`() = runTest {
        val gate = newGate()
        val first = gate.begin(SERVER_A, jwt("alice", variant = 1), persistent = true)
        val newJwt = jwt("alice", variant = 2)
        journalStore.crashBeforeWrite = { it.phase is SessionPhase.Ready }
        assertFailsWith<SimulatedCrash> { gate.begin(SERVER_A, newJwt, persistent = true) }
        journalStore.crashBeforeWrite = { false }

        val restored = assertNotNull(restartedGate().awaitSnapshot())

        assertEquals(first.token, restored.token)
        assertEquals(first.revision + 1, restored.revision)
        assertEquals(newJwt, restored.authToken)
        assertTrue(firstCleanup.calls.isEmpty())
    }

    @Test
    fun `a crash between the retiring journal and the credential removal finishes the retirement`() = runTest {
        val gate = newGate()
        val jwt = jwt("alice")
        val session = gate.begin(SERVER_A, jwt, persistent = true)

        credentialStore.crashOnRemove = true
        assertFailsWith<SimulatedCrash> { gate.retire(session.token, null, RetireReason.LOGOUT) }
        assertTrue(journalStore.stored.phase is SessionPhase.Retiring)
        assertEquals(jwt, credentialStore.persistentJwt)

        val restarted = restartedGate()

        assertTrue(restarted.isLoggedOut())
        assertNull(credentialStore.read())
        // The credentials were still available to unsubscribe the device.
        assertEquals(listOf(FakeCleanup.Call(session.token, jwt, null)), firstCleanup.calls)
        assertEquals(SessionPhase.LoggedOut, journalStore.stored.phase)
        assertNull(restarted.commitIfCurrent(session.token) { "late" })
    }

    @Test
    fun `a session without credentials after a restart is retired`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = false)

        val restarted = restartedGate()

        assertTrue(restarted.isLoggedOut())
        assertNull(restarted.awaitSnapshot())
        assertEquals(listOf(FakeCleanup.Call(session.token, null, null)), firstCleanup.calls)
        assertEquals(SessionPhase.LoggedOut, journalStore.stored.phase)
    }

    @Test
    fun `the first start without credentials purges and stays logged out`() = runTest {
        val gate = newGate()

        assertNull(gate.awaitSnapshot())
        assertTrue(gate.isLoggedOut())
        assertEquals(1, firstCleanup.purges)
        assertEquals(1, secondCleanup.purges)
        assertTrue(firstCleanup.calls.isEmpty())
        assertTrue(journalStore.stored.bootstrapped)
        assertTrue(restoreHook.restored.isEmpty())
    }

    @Test
    fun `the upgrade bootstrap purges and restores the existing login once`() = runTest {
        val jwt = jwt("alice")
        credentialStore.persistentJwt = jwt

        val gate = newGate()
        val restored = assertNotNull(gate.awaitSnapshot())

        assertEquals(SessionToken(SERVER_A, "alice", 1), restored.token)
        assertEquals(jwt, restored.authToken)
        assertEquals(listOf("purge:first", "purge:second"), events)
        assertTrue(journalStore.stored.bootstrapped)
        runCurrent()
        assertEquals(listOf(restored), restoreHook.restored)

        val restarted = restartedGate()
        assertEquals(restored, restarted.awaitSnapshot())
        runCurrent()
        assertEquals(1, firstCleanup.purges)
        assertEquals(1, restoreHook.restored.size)
    }

    @Test
    fun `a failed bootstrap purge keeps admission blocked`() = runTest {
        firstCleanup.purgeFailuresLeft = Int.MAX_VALUE
        val gate = newGate()

        assertTrue(gate.isLoggedOut())
        assertFalse(gate.readiness.value)
        assertFalse(journalStore.stored.bootstrapped)
        assertFailsWith<SessionAdmissionBlockedException> { gate.begin(SERVER_A, jwt("alice"), persistent = true) }
        assertNull(credentialStore.read())

        firstCleanup.purgeFailuresLeft = 0
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = true)
        assertTrue(journalStore.stored.bootstrapped)
        assertEquals(session, gate.awaitSnapshot())
    }

    @Test
    fun `a failed cleanup falls back to the hard purge`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = true)
        firstCleanup.failuresLeft = Int.MAX_VALUE

        assertEquals(RetireResult.RETIRED, gate.retire(session.token, null, RetireReason.LOGOUT))

        assertEquals(3, firstCleanup.attempts)
        // The bootstrap purge and the fallback purge.
        assertEquals(2, firstCleanup.purges)
        assertEquals(2, secondCleanup.purges)
        assertTrue(gate.readiness.value)
        assertEquals(SessionPhase.LoggedOut, journalStore.stored.phase)
    }

    @Test
    fun `a failed cleanup and hard purge keep admission blocked until they succeed`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = true)
        firstCleanup.failuresLeft = Int.MAX_VALUE
        firstCleanup.purgeFailuresLeft = Int.MAX_VALUE

        assertEquals(RetireResult.BLOCKED, gate.retire(session.token, null, RetireReason.LOGOUT))

        assertEquals(3, firstCleanup.attempts)
        assertTrue(gate.isLoggedOut())
        assertFalse(gate.readiness.value)
        assertNull(credentialStore.read())
        assertNull(gate.commitIfCurrent(session.token) { "late" })
        assertFailsWith<SessionAdmissionBlockedException> { gate.begin(SERVER_A, jwt("bob"), persistent = true) }
        assertNull(credentialStore.read())

        // Still blocked after a restart.
        val restarted = restartedGate()
        assertTrue(restarted.isLoggedOut())
        assertFalse(restarted.readiness.value)

        firstCleanup.failuresLeft = 0
        firstCleanup.purgeFailuresLeft = 0
        val bob = restarted.begin(SERVER_A, jwt("bob"), persistent = true)
        assertEquals(session.token, firstCleanup.calls.single().token)
        assertEquals(bob, restarted.awaitSnapshot())
        assertTrue(restarted.readiness.value)
    }

    @Test
    fun `a failed credential removal keeps admission blocked`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = true)
        credentialStore.failOnRemove = true

        assertEquals(RetireResult.BLOCKED, gate.retire(session.token, null, RetireReason.LOGOUT))
        assertTrue(gate.isLoggedOut())
        assertFailsWith<SessionAdmissionBlockedException> { gate.begin(SERVER_A, jwt("bob"), persistent = true) }

        credentialStore.failOnRemove = false
        gate.begin(SERVER_A, jwt("bob"), persistent = true)
        assertEquals("alice", firstCleanup.calls.single().token.loginName)
    }

    @Test
    fun `a stale expiry after a refresh is a no-op`() = runTest {
        val gate = newGate()
        val first = gate.begin(SERVER_A, jwt("alice", validFor = 6.days, variant = 1), persistent = true)
        val refreshed = gate.begin(SERVER_A, jwt("alice", validFor = 30.days, variant = 2), persistent = true)

        assertEquals(RetireResult.NOT_CURRENT, gate.retire(first.token, first.revision, RetireReason.EXPIRED))
        // The timer of the first revision would have fired one hour before its expiry.
        advanceTimeBy(7.days)
        runCurrent()

        assertEquals(refreshed, gate.awaitSnapshot())
        assertTrue(firstCleanup.calls.isEmpty())
    }

    @Test
    fun `renewed credentials continue the session with its local state`() = runTest {
        val gate = newGate()
        val first = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)
        val renewedJwt = jwt("alice", validFor = 7.days)

        gate.renew(first, renewedJwt)
        runCurrent()

        val renewed = SessionSnapshot(first.token, first.revision + 1, renewedJwt)
        assertEquals(renewed, gate.awaitSnapshot())
        assertEquals(renewed, gate.sessions.first())
        assertEquals(listOf(renewed), restoreHook.renewed)

        // The timer of the first credentials would have ended the session by now.
        advanceTimeBy(6.days)
        runCurrent()
        assertEquals(renewed, gate.awaitSnapshot())
        assertTrue(firstCleanup.calls.isEmpty())

        advanceTimeBy(1.days)
        runCurrent()
        assertTrue(gate.isLoggedOut())
    }

    @Test
    fun `renewed credentials are stored like the ones they replace`() = runTest {
        for (persistent in listOf(true, false)) {
            journalStore.stored = SessionJournal(bootstrapped = true)
            credentialStore = FakeCredentialStore()
            val gate = newGate()
            val first = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent)
            val renewedJwt = jwt("alice", validFor = 7.days)

            gate.renew(first, renewedJwt)

            assertEquals(StoredCredentials(renewedJwt, persistent), credentialStore.read())
            assertEquals(renewedJwt.takeIf { persistent }, restartedGate().awaitSnapshot()?.authToken)
        }
    }

    @Test
    fun `credentials that do not extend the session are ignored`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", validFor = 6.days, variant = 1), persistent = true)

        // Shortly before the maximum lifetime of a login, every response brings a token with the same expiry.
        gate.renew(session, jwt("alice", validFor = 6.days, variant = 2))
        gate.renew(session, jwt("alice", validFor = 5.days, variant = 3))
        gate.renew(session, jwt("bob", validFor = 7.days))
        gate.renew(session, "not a token")

        assertEquals(session, gate.awaitSnapshot())
        assertEquals(session.authToken, credentialStore.persistentJwt)
    }

    @Test
    fun `only the first of several responses renews the credentials`() = runTest {
        val gate = newGate()
        val first = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)
        val renewedJwt = jwt("alice", validFor = 7.days, variant = 1)
        val writeGate = CompletableDeferred<Unit>()
        credentialStore.writeGate = writeGate

        launch { gate.renew(first, renewedJwt) }
        launch { gate.renew(first, jwt("alice", validFor = 8.days, variant = 2)) }
        runCurrent()
        writeGate.complete(Unit)
        runCurrent()

        assertEquals(SessionSnapshot(first.token, first.revision + 1, renewedJwt), gate.awaitSnapshot())
    }

    @Test
    fun `a late response does not bring an ended session back`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)
        gate.retire(session.token, null, RetireReason.LOGOUT)

        gate.renew(session, jwt("alice", validFor = 7.days))

        assertTrue(gate.isLoggedOut())
        assertNull(credentialStore.read())
    }

    @Test
    fun `a renewal is finished even if it cancels the request that brought it`() = runTest {
        val gate = newGate()
        val first = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)
        val renewedJwt = jwt("alice", validFor = 7.days)

        val request = launch(start = CoroutineStart.LAZY) { gate.renew(first, renewedJwt) }
        // Like a screen that loads again as soon as the credentials change.
        backgroundScope.launch {
            gate.sessions.first { it != first }
            request.cancel()
        }
        runCurrent()
        request.start()
        runCurrent()

        assertEquals(renewedJwt, gate.awaitSnapshot()?.authToken)
        assertEquals(1, restoreHook.renewed.size)
    }

    @Test
    fun `a renewal that cannot be stored keeps the session with its credentials`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)
        credentialStore.crashOnWrite = true

        assertFailsWith<SimulatedCrash> { gate.renew(session, jwt("alice", validFor = 7.days)) }

        assertEquals(session, gate.awaitSnapshot())
        assertTrue(firstCleanup.calls.isEmpty())
    }

    @Test
    fun `a process death during a renewal keeps the session with the renewed credentials`() = runTest {
        val gate = newGate()
        val first = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)
        val renewedJwt = jwt("alice", validFor = 7.days)
        journalStore.crashBeforeWrite = { true }
        assertFailsWith<SimulatedCrash> { gate.renew(first, renewedJwt) }
        journalStore.crashBeforeWrite = { false }

        val restored = assertNotNull(restartedGate().awaitSnapshot())

        assertEquals(first.token, restored.token)
        assertEquals(renewedJwt, restored.authToken)
        assertTrue(firstCleanup.calls.isEmpty())
    }

    @Test
    fun `a running session stays ready until one hour before its expiry`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)

        // Four days left: below the rule for stored credentials, but the running session is kept.
        advanceTimeBy(2.days)
        runCurrent()
        assertEquals(session, gate.awaitSnapshot())

        advanceTimeBy(4.days - 1.hours - 1.seconds)
        runCurrent()
        assertEquals(session, gate.awaitSnapshot())
        assertTrue(firstCleanup.calls.isEmpty())

        // The timer fires at the cutoff.
        advanceTimeBy(2.seconds)
        runCurrent()
        assertTrue(gate.isLoggedOut())
        assertEquals(session.token, firstCleanup.calls.single().token)
    }

    @Test
    fun `await snapshot checks the running cutoff synchronously`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", validFor = 6.days), persistent = true)

        // The clock moves without the timer running.
        clockOffset = 2.days
        assertEquals(session, gate.awaitSnapshot())

        clockOffset = 6.days - 1.hours
        assertNull(gate.awaitSnapshot())
        runCurrent()
        assertTrue(gate.isLoggedOut())
        assertEquals(session.token, firstCleanup.calls.single().token)
    }

    @Test
    fun `a session with less than five days left is restored on startup`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", validFor = 30.days), persistent = true)
        clockOffset = 26.days

        val restarted = restartedGate()

        assertEquals(session, restarted.awaitSnapshot())
        assertEquals(session.authToken, credentialStore.persistentJwt)
        assertTrue(firstCleanup.calls.isEmpty())
    }

    @Test
    fun `a session past the running cutoff is retired on startup`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", validFor = 30.days), persistent = true)
        clockOffset = 30.days - 30.minutes

        val restarted = restartedGate()

        assertTrue(restarted.isLoggedOut())
        assertNull(credentialStore.read())
        assertEquals(session.token, firstCleanup.calls.single().token)
    }

    @Test
    fun `an upgrade with less than five days left restores the login`() = runTest {
        val stored = jwt("alice", validFor = 4.days)
        credentialStore.persistentJwt = stored

        val gate = newGate()

        val snapshot = gate.awaitSnapshot()
        assertEquals(stored, snapshot?.authToken)
        assertEquals(listOf(snapshot), restoreHook.restored)
    }

    @Test
    fun `an upgrade past the running cutoff does not restore the login`() = runTest {
        credentialStore.persistentJwt = jwt("alice", validFor = 30.minutes)

        val gate = newGate()

        assertNull(gate.awaitSnapshot())
        assertNull(credentialStore.read())
        assertTrue(restoreHook.restored.isEmpty())
    }

    @Test
    fun `an older login abort is a no-op`() = runTest {
        val gate = newGate()
        val attempt = gate.beginProvisional(SERVER_A, jwt("alice", variant = 1), persistent = true)
        assertTrue(attempt.commit())
        val refreshed = gate.begin(SERVER_A, jwt("alice", variant = 2), persistent = true)

        assertEquals(RetireResult.NOT_CURRENT, attempt.abort())

        assertEquals(refreshed, gate.awaitSnapshot())
        assertTrue(firstCleanup.calls.isEmpty())
    }

    @Test
    fun `a superseded provisional attempt can neither commit nor abort the newer one`() = runTest {
        val gate = newGate()
        val older = gate.beginProvisional(SERVER_A, jwt("alice", variant = 1), persistent = true)
        val newer = gate.beginProvisional(SERVER_A, jwt("alice", variant = 2), persistent = true)

        assertFalse(older.commit())
        assertEquals(RetireResult.NOT_CURRENT, older.abort())
        assertTrue(newer.commit())
        assertEquals(newer.snapshot, gate.awaitSnapshot())
    }

    @Test
    fun `a provisional attempt is only visible to commits that allow it`() = runTest {
        val gate = newGate()
        val attempt = gate.beginProvisional(SERVER_A, jwt("alice"), persistent = true)

        assertTrue(gate.isLoggedOut())
        assertNull(gate.awaitSnapshot())
        assertNull(gate.currentSnapshot())
        assertFalse(gate.isCurrent(attempt.token, attempt.revision))
        assertTrue(gate.isCurrent(attempt.token, attempt.revision, allowProvisional = true))
        assertFalse(gate.isCurrent(attempt.token, attempt.revision + 1, allowProvisional = true))
        assertFalse(gate.isCurrent(attempt.token, null, allowProvisional = true))
        assertNull(gate.commitIfCurrent(attempt.token) { "consumer" })
        assertEquals("key", gate.commitIfCurrent(attempt.token, attempt.revision, allowProvisional = true) { "key" })

        assertTrue(attempt.commit())
        assertEquals(attempt.snapshot, gate.sessions.first())
    }

    @Test
    fun `cancelling the caller of a provisional attempt retires it`() = runTest {
        val gate = newGate()
        gate.awaitSnapshot()
        val started = CompletableDeferred<SessionGate.Attempt>()
        val caller = launch {
            started.complete(gate.beginProvisional(SERVER_A, jwt("alice"), persistent = true))
            awaitCancellation()
        }
        val attempt = started.await()

        caller.cancel()
        runCurrent()

        assertEquals(SessionPhase.LoggedOut, journalStore.stored.phase)
        assertNull(credentialStore.read())
        assertEquals(attempt.token, firstCleanup.calls.single().token)
        assertFalse(attempt.commit())
        assertNull(gate.commitIfCurrent(attempt.token, attempt.revision, allowProvisional = true) { "key" })
    }

    @Test
    fun `a caller that completes without committing retires the attempt`() = runTest {
        val gate = newGate()
        val attempt = async { gate.beginProvisional(SERVER_A, jwt("alice"), persistent = true) }.await()
        runCurrent()

        assertEquals(SessionPhase.LoggedOut, journalStore.stored.phase)
        assertFalse(attempt.commit())
    }

    @Test
    fun `a committed attempt survives the completion of its caller`() = runTest {
        val gate = newGate()
        val attempt = async {
            val attempt = gate.beginProvisional(SERVER_A, jwt("alice"), persistent = true)
            assertTrue(attempt.commit())
            attempt
        }.await()
        runCurrent()

        assertEquals(attempt.snapshot, gate.awaitSnapshot())
        assertTrue(firstCleanup.calls.isEmpty())
    }

    @Test
    fun `the watchdog retires an attempt that is left open`() = runTest {
        val gate = newGate(provisionalTimeout = 2.minutes)
        val started = CompletableDeferred<SessionGate.Attempt>()
        val caller = launch {
            started.complete(gate.beginProvisional(SERVER_A, jwt("alice"), persistent = true))
            awaitCancellation()
        }
        val attempt = started.await()

        advanceTimeBy(2.minutes - 1.seconds)
        assertTrue(gate.isCurrent(attempt.token, attempt.revision, allowProvisional = true))
        advanceTimeBy(2.seconds)
        runCurrent()

        assertFalse(gate.isCurrent(attempt.token, attempt.revision, allowProvisional = true))
        assertEquals(SessionPhase.LoggedOut, journalStore.stored.phase)
        caller.cancel()
    }

    @Test
    fun `a provisional attempt is retired on the next start after a crash`() = runTest {
        val gate = newGate()
        val started = CompletableDeferred<SessionGate.Attempt>()
        // The caller of the abandoned gate is still waiting when the process dies.
        val caller = launch {
            started.complete(gate.beginProvisional(SERVER_A, jwt("alice"), persistent = true))
            awaitCancellation()
        }
        val attempt = started.await()

        val restarted = restartedGate()

        assertTrue(restarted.isLoggedOut())
        assertNull(credentialStore.read())
        assertEquals(attempt.token, firstCleanup.calls.single().token)
        caller.cancel()
    }

    @Test
    fun `commits are rejected after the session was retired or replaced`() = runTest {
        val gate = newGate()
        val a = gate.begin(SERVER_A, jwt("alice"), persistent = true)
        assertEquals("A", gate.commitIfCurrent(a.token) { "A" })

        gate.retire(a.token, null, RetireReason.LOGOUT)
        assertNull(gate.commitIfCurrent(a.token) { "A" })

        val b = gate.begin(SERVER_A, jwt("bob"), persistent = true)
        assertNull(gate.commitIfCurrent(a.token) { "A" })
        assertEquals("B", gate.commitIfCurrent(b.token) { "B" })
        assertEquals(RetireResult.NOT_CURRENT, gate.retire(a.token, null, RetireReason.EXPIRED))
        assertEquals(b, gate.awaitSnapshot())
    }

    @Test
    fun `a server change retires a session of another server only`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = true)
        var applied = 0

        gate.changeServer(SERVER_A) { applied++ }
        assertEquals(session, gate.awaitSnapshot())

        gate.changeServer(SERVER_B) {
            applied++
            // The session is already ended when the server changes.
            assertNull(credentialStore.read())
        }
        assertEquals(2, applied)
        assertTrue(gate.isLoggedOut())
        assertEquals(session.token, firstCleanup.calls.single().token)
    }

    @Test
    fun `a commit does not wait for a transition that waits for its credentials`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice", variant = 1), persistent = true)
        val writeGate = CompletableDeferred<Unit>()
        credentialStore.writeGate = writeGate

        val refresh = async { gate.begin(SERVER_A, jwt("alice", variant = 2), persistent = true) }
        runCurrent()
        assertFalse(refresh.isCompleted)

        // The transition lock is held, the commit lock is not.
        val commit = async { gate.commitIfCurrent(session.token) { "committed" } }
        runCurrent()
        assertTrue(commit.isCompleted)
        assertEquals("committed", commit.await())

        writeGate.complete(Unit)
        assertEquals(session.revision + 1, refresh.await().revision)
    }

    @Test
    fun `a retirement waits for a running commit and later commits are rejected`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = true)
        val blockGate = CompletableDeferred<Unit>()

        val commit = async {
            gate.commitIfCurrent(session.token) {
                blockGate.await()
                "written"
            }
        }
        runCurrent()
        val retire = async { gate.retire(session.token, null, RetireReason.LOGOUT) }
        runCurrent()
        assertFalse(retire.isCompleted)
        assertTrue(firstCleanup.calls.isEmpty())

        blockGate.complete(Unit)
        assertEquals("written", commit.await())
        assertEquals(RetireResult.RETIRED, retire.await())
        assertNull(gate.commitIfCurrent(session.token) { "late" })
    }

    @Test
    fun `nested gated calls fail instead of deadlocking`() = runTest {
        val gate = newGate()
        val session = gate.begin(SERVER_A, jwt("alice"), persistent = true)

        assertFailsWith<IllegalStateException> {
            gate.commitIfCurrent(session.token) {
                gate.commitIfCurrent(session.token) { "nested" }
            }
        }
        assertFailsWith<IllegalStateException> {
            gate.commitIfCurrent(session.token) {
                gate.retire(session.token, null, RetireReason.LOGOUT)
            }
        }
        assertEquals(session, gate.awaitSnapshot())
    }

    @Test
    fun `the one day credentials of a login that is not remembered are admitted`() = runTest {
        val gate = newGate()

        val session = gate.begin(SERVER_A, jwt("alice", validFor = 1.days), persistent = false)

        assertEquals(session, gate.awaitSnapshot())
    }

    @Test
    fun `invalid or almost expired credentials are not admitted`() = runTest {
        val gate = newGate()

        assertFailsWith<IllegalArgumentException> { gate.begin(SERVER_A, "garbage", persistent = true) }
        assertFailsWith<IllegalArgumentException> {
            gate.begin(SERVER_A, jwt("alice", validFor = 59.minutes), persistent = true)
        }
        assertNull(credentialStore.read())
        assertTrue(gate.isLoggedOut())
    }
}
