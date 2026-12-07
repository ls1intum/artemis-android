package de.tum.informatics.www1.artemis.native_app.core.test

import de.tum.informatics.www1.artemis.native_app.core.common.session.DecodedCredentials
import de.tum.informatics.www1.artemis.native_app.core.common.session.RetireReason
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionCredentialStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournal
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournalStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.StoredCredentials
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope

/**
 * A real [SessionGate] over in-memory stores for tests. The credentials are the login name itself and never expire.
 * Pass a [scope] that runs on the test dispatcher, so that the gate's own coroutines are controlled by the test.
 * If [recovery] is given, the startup recovery, and with it the readiness of the gate, waits for it.
 */
class TestSessionGate private constructor(
    scope: CoroutineScope,
    var serverUrl: String,
    private val cleanups: List<SessionEndCleanup>,
    recovery: CompletableDeferred<Unit>?,
    private val journalStore: JournalStore,
    private val credentialStore: CredentialStore
) {

    constructor(
        scope: CoroutineScope,
        serverUrl: String = "https://artemis.example/",
        cleanups: List<SessionEndCleanup> = emptyList(),
        recovery: CompletableDeferred<Unit>? = null
    ) : this(scope, serverUrl, cleanups, recovery, JournalStore(), CredentialStore())

    /**
     * A new gate over the stores of this one, like after a restart of the process. Its startup recovery restores the
     * session and waits for [recovery], if given.
     */
    fun restart(scope: CoroutineScope, recovery: CompletableDeferred<Unit>? = null): TestSessionGate =
        TestSessionGate(scope, serverUrl, cleanups, recovery, journalStore, credentialStore)

    private class JournalStore : SessionJournalStore {
        private var stored = SessionJournal()

        var recovery: CompletableDeferred<Unit>? = null

        override suspend fun read(): SessionJournal {
            recovery?.await()
            return stored
        }

        override suspend fun write(journal: SessionJournal) {
            stored = journal
        }
    }

    private class CredentialStore : SessionCredentialStore {
        private var stored: StoredCredentials? = null

        override suspend fun read(): StoredCredentials? = stored

        override suspend fun write(jwt: String, persistent: Boolean) {
            stored = StoredCredentials(jwt, persistent)
        }

        override suspend fun remove() {
            stored = null
        }

        override fun decode(jwt: String): DecodedCredentials? =
            jwt.takeIf { it.isNotEmpty() }?.let { DecodedCredentials(loginName = it, expiresAt = null) }
    }

    init {
        journalStore.recovery = recovery
    }

    private val environment = object : SessionEnvironment {
        override suspend fun currentServerUrl(): String = serverUrl

        override fun cleanups(): List<SessionEndCleanup> = cleanups

        override fun restoreHooks(): List<SessionRestoreHook> = emptyList()
    }

    val gate = SessionGate(journalStore, credentialStore, environment, scope)

    /**
     * Starts and admits a session of [loginName] on [serverUrl]. The auth token of the session is [loginName].
     */
    suspend fun login(loginName: String = "user"): SessionSnapshot =
        gate.begin(serverUrl = serverUrl, jwt = loginName, persistent = true)

    /**
     * Ends the admitted session, if any.
     */
    suspend fun logout() {
        val snapshot = gate.currentSnapshot() ?: return
        gate.retire(snapshot.token, null, RetireReason.LOGOUT)
    }
}
