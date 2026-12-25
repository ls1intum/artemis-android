package de.tum.informatics.www1.artemis.native_app.core.common.session

import kotlinx.coroutines.CompletableDeferred
import kotlin.time.Instant

/**
 * Thrown by the fakes to simulate a process death: it is an [Error], so the gate does not handle it and stops at
 * this point, like a killed process would. A new gate over the same stores then plays the next start.
 */
class SimulatedCrash : Error("simulated process death")

/**
 * Test JWTs have the format `login@expiresAtEpochMillis#variant`.
 */
fun testJwt(login: String, expiresAt: Instant, variant: Int = 0): String =
    "$login@${expiresAt.toEpochMilliseconds()}#$variant"

class FakeJournalStore : SessionJournalStore {
    var stored = SessionJournal()

    /**
     * Crashes before the journal write for which this returns true.
     */
    var crashBeforeWrite: (SessionJournal) -> Boolean = { false }

    override suspend fun read(): SessionJournal = stored

    override suspend fun write(journal: SessionJournal) {
        if (crashBeforeWrite(journal)) throw SimulatedCrash()
        stored = journal
    }
}

class FakeCredentialStore : SessionCredentialStore {
    var persistentJwt: String? = null
    var memoryJwt: String? = null

    var crashOnWrite = false
    var crashOnRemove = false
    var failOnRemove = false

    /**
     * If set, writes wait for it.
     */
    var writeGate: CompletableDeferred<Unit>? = null

    override suspend fun read(): StoredCredentials? {
        memoryJwt?.let { return StoredCredentials(it, persistent = false) }
        return persistentJwt?.let { StoredCredentials(it, persistent = true) }
    }

    override suspend fun write(jwt: String, persistent: Boolean) {
        writeGate?.await()
        if (crashOnWrite) throw SimulatedCrash()
        if (persistent) {
            persistentJwt = jwt
            memoryJwt = null
        } else {
            memoryJwt = jwt
            persistentJwt = null
        }
    }

    override suspend fun remove() {
        if (crashOnRemove) throw SimulatedCrash()
        if (failOnRemove) throw IllegalStateException("remove failed")
        persistentJwt = null
        memoryJwt = null
    }

    override fun decode(jwt: String): DecodedCredentials? {
        val login = jwt.substringBefore("@", missingDelimiterValue = "")
        val expiresAt = jwt.substringAfter("@").substringBefore("#").toLongOrNull() ?: return null
        if (login.isEmpty()) return null
        return DecodedCredentials(login, Instant.fromEpochMilliseconds(expiresAt))
    }

    /**
     * The state after a process death: only persistent credentials survive.
     */
    fun afterProcessDeath(): FakeCredentialStore = FakeCredentialStore().also { it.persistentJwt = persistentJwt }
}

class FakeCleanup(
    override val id: String,
    override val order: Int,
    private val events: MutableList<String>,
    private val credentialStore: () -> SessionCredentialStore? = { null }
) : SessionEndCleanup {

    data class Call(
        val token: SessionToken,
        val authToken: String?,
        val credentialsAtCall: StoredCredentials?
    )

    val calls = mutableListOf<Call>()
    var purges = 0
    var failuresLeft = 0
    var purgeFailuresLeft = 0
    var attempts = 0
    var purgeAttempts = 0

    override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) {
        attempts++
        if (failuresLeft > 0) {
            failuresLeft--
            throw IllegalStateException("cleanup $id failed")
        }
        calls += Call(ended, authToken, credentialStore()?.read())
        events += "cleanup:$id:${ended.loginName}"
    }

    override suspend fun hardPurge() {
        purgeAttempts++
        if (purgeFailuresLeft > 0) {
            purgeFailuresLeft--
            throw IllegalStateException("purge $id failed")
        }
        purges++
        events += "purge:$id"
    }
}

class FakeEnvironment(
    var serverUrl: String,
    private val cleanups: List<SessionEndCleanup>,
    private val restoreHooks: List<SessionRestoreHook> = emptyList()
) : SessionEnvironment {
    override suspend fun currentServerUrl(): String = serverUrl

    override fun cleanups(): List<SessionEndCleanup> = cleanups

    override fun restoreHooks(): List<SessionRestoreHook> = restoreHooks
}

class RecordingRestoreHook : SessionRestoreHook {
    val restored = mutableListOf<SessionSnapshot>()
    val renewed = mutableListOf<SessionSnapshot>()

    override suspend fun onRestoredAfterBootstrap(snapshot: SessionSnapshot) {
        restored += snapshot
    }

    override suspend fun onCredentialsRenewed(snapshot: SessionSnapshot) {
        renewed += snapshot
    }
}
