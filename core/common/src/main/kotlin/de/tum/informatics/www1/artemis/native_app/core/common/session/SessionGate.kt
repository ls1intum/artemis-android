package de.tum.informatics.www1.artemis.native_app.core.common.session

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The single boundary of the login session. It owns the credentials (through [SessionCredentialStore]) and a durable
 * journal, and it decides whether work that belongs to a session may still commit local results.
 *
 * Locks: transitions hold `transitionMutex` and take `commitMutex` only briefly to publish a state change, the order is
 * always transitionMutex -> commitMutex. [commitIfCurrent] only takes commitMutex, so a commit never waits for a
 * transition that waits for the network. Nothing may wait for the network, for authentication or for a flow while
 * holding commitMutex, and gated calls must not be nested.
 */
class SessionGate(
    private val journalStore: SessionJournalStore,
    private val credentialStore: SessionCredentialStore,
    private val environment: SessionEnvironment,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val clock: Clock = Clock.System,
    private val provisionalTimeout: Duration = 2.minutes,
    private val cleanupAttempts: Int = 3
) {

    companion object {
        private const val TAG = "SessionGate"

        /**
         * Credentials that expire sooner are not admitted when they are stored or restored.
         */
        val MIN_REMAINING_VALIDITY: Duration = 5.days

        /**
         * An admitted session ends this long before its credentials expire.
         */
        val RUNNING_EXPIRY_TOLERANCE: Duration = 1.hours
    }

    private class Live(
        val snapshot: SessionSnapshot,
        val expiresAt: Instant?
    ) {
        val token: SessionToken get() = snapshot.token
        val revision: Long get() = snapshot.revision
    }

    private sealed interface Published {
        data object Unknown : Published

        data class Known(val snapshot: SessionSnapshot?) : Published
    }

    /**
     * Marks the coroutine context of a running commit, so that nested gated calls fail instead of deadlocking.
     */
    private object InCommit : CoroutineContext.Element, CoroutineContext.Key<InCommit> {
        override val key: CoroutineContext.Key<*> get() = this
    }

    private val transitionMutex = Mutex()
    private val commitMutex = Mutex()

    /**
     * The admitted session, written only under commitMutex.
     */
    @Volatile
    private var live: Live? = null

    /**
     * The credentials of an open provisional attempt, written only under commitMutex.
     */
    @Volatile
    private var provisional: Live? = null

    /**
     * Guarded by transitionMutex.
     */
    private var journal = SessionJournal()

    /**
     * Guarded by transitionMutex. False until the journal was read successfully.
     */
    private var journalLoaded = false

    /**
     * Guarded by transitionMutex.
     */
    private var openAttempt: Attempt? = null

    @Volatile
    private var blocked = false

    @Volatile
    private var expiryJob: Job? = null

    private val _readiness = MutableStateFlow(false)

    /**
     * False during startup recovery, during every transition and while admission is blocked.
     */
    val readiness: StateFlow<Boolean> = _readiness.asStateFlow()

    private val published = MutableStateFlow<Published>(Published.Unknown)

    /**
     * The admitted session, or null when logged out. Emits once the startup recovery has finished, a provisional
     * attempt is never emitted.
     */
    val sessions: Flow<SessionSnapshot?> = published
        .onStart { start() }
        .filterIsInstance<Published.Known>()
        .map { it.snapshot }
        .distinctUntilChanged()

    private val started = AtomicBoolean(false)
    private val recovered = CompletableDeferred<Unit>()

    /**
     * Starts the startup recovery. Idempotent, all other entry points start it as well.
     */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            var restored: SessionSnapshot? = null
            try {
                transitionMutex.withLock {
                    try {
                        restored = recoverLocked()
                    } finally {
                        if (published.value == Published.Unknown) {
                            publishLocked(live)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Session recovery failed", e)
                blocked = true
            } finally {
                _readiness.value = !blocked
                recovered.complete(Unit)
            }

            // Requested only after the transition lock was released.
            restored?.let { snapshot -> runRestoreHooks { it.onRestoredAfterBootstrap(snapshot) } }
        }
    }

    /**
     * The admitted session, without waiting for readiness.
     */
    fun currentSnapshot(): SessionSnapshot? = live?.snapshot

    /**
     * Waits until the gate is ready and returns the admitted session, or null when logged out. Credentials past the
     * running cutoff (see [RUNNING_EXPIRY_TOLERANCE]) are never returned, their session is retired instead.
     */
    suspend fun awaitSnapshot(): SessionSnapshot? {
        start()
        readiness.first { it }
        val current = live ?: return null
        if (!isStillRunning(current.expiresAt)) {
            scope.launch { retireQuietly(current.token, current.revision, RetireReason.EXPIRED) }
            return null
        }
        return current.snapshot
    }

    /**
     * Waits until the gate is ready, for work that may have started the process and must not mistake a session that
     * is not restored yet for an ended one. Call it before [commitIfCurrent] or [isCurrent], never inside a commit.
     * @return false if the gate is still not ready after [timeout].
     */
    suspend fun awaitReady(timeout: Duration): Boolean =
        withTimeoutOrNull(timeout) {
            awaitSnapshot()
            true
        } ?: false

    /**
     * Non-mutating check whether [token] (and [revision], if given) is the admitted session. A provisional attempt
     * only matches with [allowProvisional] and its exact revision.
     */
    fun isCurrent(token: SessionToken, revision: Long? = null, allowProvisional: Boolean = false): Boolean {
        val current = live
        if (current != null && current.token == token && (revision == null || revision == current.revision)) {
            return true
        }
        val attempt = provisional
        return allowProvisional && attempt != null && attempt.token == token && revision == attempt.revision
    }

    /**
     * Runs [block] only if [token] is current (see [isCurrent]), and keeps it current until [block] returned.
     * [block] may only do finite local persistence (database transactions, DataStore edits, notification posts,
     * awaited WorkManager enqueues), never network calls, waits for authentication or flows, or gated calls.
     * @return the result of [block], or null if the session is not current.
     */
    suspend fun <T> commitIfCurrent(
        token: SessionToken,
        revision: Long? = null,
        allowProvisional: Boolean = false,
        block: suspend () -> T
    ): T? {
        check(currentCoroutineContext()[InCommit] == null) { "Gated commits must not be nested" }
        return commitMutex.withLock {
            if (isCurrent(token, revision, allowProvisional)) {
                withContext(InCommit) { block() }
            } else null
        }
    }

    /**
     * Starts and immediately admits a session, see [beginProvisional].
     */
    suspend fun begin(serverUrl: String, jwt: String, persistent: Boolean): SessionSnapshot =
        transition { beginLocked(serverUrl, jwt, persistent, provisionalStart = false, callerJob = null).snapshot }

    /**
     * Ends a session of another identity, then writes the credentials of a new session that is only admitted once
     * [Attempt.commit] is called. A refresh of the same identity keeps the generation. If the calling coroutine
     * completes without committing or aborting, or the attempt is left open longer than the provisional timeout, the
     * attempt is retired.
     * @throws SessionAdmissionBlockedException if the local state of an ended session could not be removed.
     */
    suspend fun beginProvisional(serverUrl: String, jwt: String, persistent: Boolean): Attempt {
        val callerJob = currentCoroutineContext()[Job]
        return transition { beginLocked(serverUrl, jwt, persistent, provisionalStart = true, callerJob = callerJob) }
    }

    /**
     * Ends [expectedToken], or only its [expectedRevision] if given, and removes its credentials and local state.
     * Nothing happens if the target is no longer current.
     */
    suspend fun retire(expectedToken: SessionToken, expectedRevision: Long?, reason: RetireReason): RetireResult =
        transition { retireLocked(expectedToken, expectedRevision, reason) }

    /**
     * Continues the session of [expected] with the credentials [jwt], which the server renewed. The session keeps its
     * generation and thus its local state. Nothing happens if [expected] is no longer current, or if [jwt] belongs to
     * another login or does not expire later.
     */
    suspend fun renew(expected: SessionSnapshot, jwt: String) {
        val expiresAt = live?.takeIf { it.snapshot == expected }?.expiresAt ?: return
        val decoded = credentialStore.decode(jwt) ?: return
        val renewedExpiresAt = decoded.expiresAt ?: return
        // Shortly before the maximum lifetime of a login, every response brings new credentials with the same expiry.
        if (decoded.loginName != expected.token.loginName || renewedExpiresAt <= expiresAt) return

        transition {
            val ready = journal.phase as? SessionPhase.Ready
            // Another response was first, or the session has ended in the meantime.
            if (ready == null || ready.revision != expected.revision) return@transition

            credentialStore.write(jwt, ready.persistent)
            val revision = journal.credentialRevision + 1
            persist(journal.copy(credentialRevision = revision, phase = ready.copy(revision = revision)))

            val renewed = Live(SessionSnapshot(ready.token, revision, jwt), renewedExpiresAt)
            publishLocked(renewed)
            scheduleExpiry(renewed)
            // Not by the caller: a screen that loads again with the new credentials cancels the request that brought them.
            scope.launch { runRestoreHooks { it.onCredentialsRenewed(renewed.snapshot) } }
        }
    }

    /**
     * Ends the active session if it belongs to another server, then runs [applyServerUrl].
     */
    suspend fun changeServer(serverUrl: String, applyServerUrl: suspend () -> Unit) {
        transition {
            val token = activeTokenLocked()
            if (token != null && token.serverUrl != serverUrl) {
                retireLocked(token, null, RetireReason.SERVER_CHANGED)
            }
            applyServerUrl()
        }
    }

    /**
     * A started session that is not yet admitted, see [beginProvisional].
     */
    inner class Attempt internal constructor(
        val snapshot: SessionSnapshot,
        internal val expiresAt: Instant?
    ) {
        val token: SessionToken get() = snapshot.token
        val revision: Long get() = snapshot.revision

        private val settled = AtomicBoolean(false)

        @Volatile
        internal var watchdog: Job? = null

        internal val isSettled: Boolean get() = settled.get()

        internal fun settle() {
            settled.set(true)
            watchdog?.cancel()
        }

        /**
         * Admits the session. @return false if the attempt was retired or replaced in the meantime.
         */
        suspend fun commit(): Boolean = transition { commitLocked(this) }

        suspend fun abort(): RetireResult = retire(token, revision, RetireReason.LOGIN_ABORTED)
    }

    private suspend fun <T> transition(block: suspend () -> T): T {
        check(currentCoroutineContext()[InCommit] == null) { "Transitions must not run inside a gated commit" }
        start()
        recovered.await()
        // Runs in the gate's scope, so that the caller's cancellation cannot interrupt a transition halfway.
        return scope.async {
            transitionMutex.withLock {
                _readiness.value = false
                try {
                    block()
                } finally {
                    _readiness.value = !blocked
                }
            }
        }.await()
    }

    private suspend fun recoverLocked(): SessionSnapshot? {
        journal = journalStore.read()
        journalLoaded = true

        (journal.phase as? SessionPhase.Retiring)?.let { retiring ->
            if (finishRetirementLocked(retiring, null) == RetireResult.BLOCKED) return null
        }

        (journal.phase as? SessionPhase.Starting)?.let { starting ->
            val restored = validStoredCredentials()
            val isCompletedRefresh = !starting.provisional &&
                    starting.refresh &&
                    restored?.second?.loginName == starting.token.loginName &&
                    environment.currentServerUrl() == starting.token.serverUrl
            if (isCompletedRefresh) {
                persist(
                    journal.copy(
                        phase = SessionPhase.Ready(starting.token, starting.revision, starting.persistent)
                    )
                )
            } else if (retireLocked(starting.token, starting.revision, RetireReason.INTERRUPTED_START) ==
                RetireResult.BLOCKED
            ) {
                return null
            }
        }

        var isBootstrapStart = false
        if (!journal.bootstrapped) {
            // First start of this app version: the history of the local state is unknown.
            if (!hardPurgeLocked()) {
                blocked = true
                return null
            }
            persist(journal.copy(bootstrapped = true))
            isBootstrapStart = true
        }
        blocked = false

        when (val phase = journal.phase) {
            is SessionPhase.Ready -> {
                val restored = validStoredCredentials()
                if (restored != null &&
                    restored.second.loginName == phase.token.loginName &&
                    environment.currentServerUrl() == phase.token.serverUrl
                ) {
                    val restoredLive = Live(
                        SessionSnapshot(phase.token, phase.revision, restored.first.jwt),
                        restored.second.expiresAt
                    )
                    publishLocked(restoredLive)
                    scheduleExpiry(restoredLive)
                } else {
                    retireLocked(phase.token, null, RetireReason.CREDENTIALS_LOST)
                }
            }

            SessionPhase.LoggedOut -> {
                val stored = credentialStore.read() ?: return null
                val decoded = credentialStore.decode(stored.jwt)
                if (decoded == null || !isStillRunning(decoded.expiresAt)) {
                    credentialStore.remove()
                    return null
                }
                val attempt = beginLocked(
                    serverUrl = environment.currentServerUrl(),
                    jwt = stored.jwt,
                    persistent = stored.persistent,
                    provisionalStart = false,
                    callerJob = null,
                    isRestore = true
                )
                if (isBootstrapStart) return attempt.snapshot
            }

            else -> Unit
        }
        return null
    }

    private suspend fun beginLocked(
        serverUrl: String,
        jwt: String,
        persistent: Boolean,
        provisionalStart: Boolean,
        callerJob: Job?,
        isRestore: Boolean = false
    ): Attempt {
        val decoded = credentialStore.decode(jwt)
        val isAcceptable = decoded != null &&
                if (isRestore) isStillRunning(decoded.expiresAt) else isValid(decoded.expiresAt)
        require(decoded != null && isAcceptable) { "The credentials are invalid or about to expire" }

        ensureAdmissionLocked()

        // An attempt that was never committed is superseded.
        (journal.phase as? SessionPhase.Starting)?.let { starting ->
            requireNotBlocked(retireLocked(starting.token, starting.revision, RetireReason.REPLACED))
        }

        val active = journal.phase as? SessionPhase.Ready
        val isRefresh = active != null &&
                active.token.serverUrl == serverUrl &&
                active.token.loginName == decoded.loginName
        if (active != null && !isRefresh) {
            requireNotBlocked(retireLocked(active.token, null, RetireReason.REPLACED))
        }

        val token = if (active != null && isRefresh) {
            active.token
        } else {
            SessionToken(serverUrl, decoded.loginName, journal.generation + 1)
        }
        val revision = journal.credentialRevision + 1

        persist(
            journal.copy(
                generation = maxOf(journal.generation, token.generation),
                credentialRevision = revision,
                phase = SessionPhase.Starting(token, revision, persistent, provisionalStart, isRefresh)
            )
        )

        try {
            credentialStore.write(jwt, persistent)
        } catch (e: Exception) {
            // The credentials are in an unknown state, nothing of this attempt is admitted.
            retireLocked(token, revision, RetireReason.LOGIN_ABORTED)
            throw e
        }

        val attempt = Attempt(SessionSnapshot(token, revision, jwt), decoded.expiresAt)
        if (!provisionalStart) {
            check(commitLocked(attempt))
            return attempt
        }

        commitMutex.withLock {
            provisional = Live(attempt.snapshot, attempt.expiresAt)
        }
        openAttempt = attempt

        callerJob?.invokeOnCompletion {
            if (!attempt.isSettled) {
                scope.launch { retireQuietly(token, revision, RetireReason.LOGIN_ABORTED) }
            }
        }
        attempt.watchdog = scope.launch {
            delay(provisionalTimeout)
            if (!attempt.isSettled) {
                retireQuietly(token, revision, RetireReason.LOGIN_ABORTED)
            }
        }
        return attempt
    }

    private suspend fun commitLocked(attempt: Attempt): Boolean {
        val starting = journal.phase as? SessionPhase.Starting ?: return false
        if (starting.token != attempt.token || starting.revision != attempt.revision) return false

        persist(journal.copy(phase = SessionPhase.Ready(starting.token, starting.revision, starting.persistent)))

        val admitted = Live(attempt.snapshot, attempt.expiresAt)
        publishLocked(admitted)
        if (openAttempt === attempt) openAttempt = null
        attempt.settle()
        scheduleExpiry(admitted)
        return true
    }

    private suspend fun retireLocked(
        expected: SessionToken,
        expectedRevision: Long?,
        reason: RetireReason
    ): RetireResult {
        val phase = journal.phase
        if (phase is SessionPhase.Retiring) {
            return if (phase.token == expected) finishRetirementLocked(phase, null) else RetireResult.NOT_CURRENT
        }

        val token = when (phase) {
            is SessionPhase.Ready -> phase.token
            is SessionPhase.Starting -> phase.token
            else -> return RetireResult.NOT_CURRENT
        }
        val revision = when (phase) {
            is SessionPhase.Ready -> phase.revision
            is SessionPhase.Starting -> phase.revision
            else -> return RetireResult.NOT_CURRENT
        }
        if (token != expected || (expectedRevision != null && expectedRevision != revision)) {
            return RetireResult.NOT_CURRENT
        }

        val authToken = provisional?.takeIf { it.token == token }?.snapshot?.authToken
            ?: live?.takeIf { it.token == token }?.snapshot?.authToken

        // Step A: from here on no commit of the ended session is accepted.
        val retiring = SessionPhase.Retiring(token, reason, credentialsRemoved = false, cleanupDone = emptySet())
        commitMutex.withLock {
            persist(journal.copy(phase = retiring))
            live = null
            provisional = null
            published.value = Published.Known(null)
        }
        expiryJob?.cancel()
        expiryJob = null
        openAttempt?.settle()
        openAttempt = null

        return finishRetirementLocked(retiring, authToken)
    }

    /**
     * Step B (remove the credentials), C (run the cleanups, journaling each success, falling back to the hard
     * purge) and D (logged out).
     */
    private suspend fun finishRetirementLocked(
        retiring: SessionPhase.Retiring,
        authTokenHint: String?
    ): RetireResult {
        var current = retiring
        try {
            var authToken = authTokenHint
            if (!current.credentialsRemoved) {
                if (authToken == null) authToken = storedJwtOf(current.token)
                credentialStore.remove()
                current = current.copy(credentialsRemoved = true)
                persist(journal.copy(phase = current))
            }

            var failed = false
            for (cleanup in sortedCleanups()) {
                if (cleanup.id in current.cleanupDone) continue
                val succeeded = runWithAttempts("Cleanup ${cleanup.id}") {
                    cleanup.onSessionEnded(current.token, authToken)
                }
                if (!succeeded) {
                    failed = true
                    break
                }
                current = current.copy(cleanupDone = current.cleanupDone + cleanup.id)
                persist(journal.copy(phase = current))
            }

            if (failed && !hardPurgeLocked()) {
                blocked = true
                return RetireResult.BLOCKED
            }

            persist(journal.copy(phase = SessionPhase.LoggedOut))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not finish the retirement of a session", e)
            blocked = true
            return RetireResult.BLOCKED
        }

        blocked = !journal.bootstrapped
        return RetireResult.RETIRED
    }

    private suspend fun ensureAdmissionLocked() {
        // The startup recovery could not even read the journal, it is retried before anything is admitted.
        if (!journalLoaded) recoverLocked()

        (journal.phase as? SessionPhase.Retiring)?.let { retiring ->
            requireNotBlocked(finishRetirementLocked(retiring, null))
        }
        if (!journal.bootstrapped) {
            if (!hardPurgeLocked()) {
                blocked = true
                throw SessionAdmissionBlockedException()
            }
            persist(journal.copy(bootstrapped = true))
        }
        blocked = false
    }

    private suspend fun hardPurgeLocked(): Boolean {
        var succeeded = true
        for (cleanup in sortedCleanups()) {
            if (!runWithAttempts("Hard purge ${cleanup.id}") { cleanup.hardPurge() }) {
                succeeded = false
            }
        }
        return succeeded
    }

    private suspend fun runWithAttempts(name: String, block: suspend () -> Unit): Boolean {
        repeat(cleanupAttempts) { attempt ->
            try {
                block()
                return true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "$name failed (attempt ${attempt + 1} of $cleanupAttempts)", e)
            }
        }
        return false
    }

    private fun sortedCleanups(): List<SessionEndCleanup> = environment.cleanups().sortedBy { it.order }

    private suspend fun publishLocked(admitted: Live?) {
        commitMutex.withLock {
            live = admitted
            provisional = null
            published.value = Published.Known(admitted?.snapshot)
        }
    }

    private suspend fun persist(newJournal: SessionJournal) {
        journalStore.write(newJournal)
        journal = newJournal
    }

    private fun activeTokenLocked(): SessionToken? = when (val phase = journal.phase) {
        is SessionPhase.Ready -> phase.token
        is SessionPhase.Starting -> phase.token
        else -> null
    }

    private suspend fun storedJwtOf(token: SessionToken): String? {
        val stored = credentialStore.read() ?: return null
        return stored.jwt.takeIf { credentialStore.decode(it)?.loginName == token.loginName }
    }

    private suspend fun validStoredCredentials(): Pair<StoredCredentials, DecodedCredentials>? {
        val stored = credentialStore.read() ?: return null
        val decoded = credentialStore.decode(stored.jwt) ?: return null
        return if (isStillRunning(decoded.expiresAt)) stored to decoded else null
    }

    /**
     * The rule for the credentials of a new login. A session that was already admitted is restored as long as
     * [isStillRunning]: ending it earlier would unregister push notifications and delete unsent messages.
     */
    private fun isValid(expiresAt: Instant?): Boolean =
        expiresAt == null || expiresAt - clock.now() > MIN_REMAINING_VALIDITY

    /**
     * The rule for an admitted session, also when it is restored on startup, the same moment as the expiry timer.
     */
    private fun isStillRunning(expiresAt: Instant?): Boolean =
        expiresAt == null || clock.now() < expiresAt - RUNNING_EXPIRY_TOLERANCE

    private fun scheduleExpiry(admitted: Live) {
        expiryJob?.cancel()
        val expiresAt = admitted.expiresAt ?: return
        expiryJob = scope.launch {
            delay((expiresAt - RUNNING_EXPIRY_TOLERANCE) - clock.now())
            retireQuietly(admitted.token, admitted.revision, RetireReason.EXPIRED)
        }
    }

    private suspend fun retireQuietly(token: SessionToken, revision: Long?, reason: RetireReason) {
        try {
            retire(token, revision, reason)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not retire the session ($reason)", e)
        }
    }

    private fun requireNotBlocked(result: RetireResult) {
        if (result == RetireResult.BLOCKED) throw SessionAdmissionBlockedException()
    }

    private suspend fun runRestoreHooks(run: suspend (SessionRestoreHook) -> Unit) {
        for (hook in environment.restoreHooks()) {
            try {
                run(hook)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Restore hook failed", e)
            }
        }
    }
}
