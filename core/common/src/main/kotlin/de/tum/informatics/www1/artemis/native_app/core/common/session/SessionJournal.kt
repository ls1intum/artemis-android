package de.tum.informatics.www1.artemis.native_app.core.common.session

/**
 * The durable state of the [SessionGate]. Every transition is written here before its effects happen, so that an
 * interrupted transition is finished on the next start instead of admitting a half started or half ended session.
 */
data class SessionJournal(
    val generation: Long = 0L,
    val credentialRevision: Long = 0L,
    val phase: SessionPhase = SessionPhase.LoggedOut,
    val bootstrapped: Boolean = false
)

sealed interface SessionPhase {

    /**
     * No session is active.
     */
    data object LoggedOut : SessionPhase

    /**
     * Credentials of [token] are being written. A provisional start is only admitted once it is committed, a
     * refresh keeps the identity of the active session.
     */
    data class Starting(
        val token: SessionToken,
        val revision: Long,
        val persistent: Boolean,
        val provisional: Boolean,
        val refresh: Boolean
    ) : SessionPhase

    data class Ready(
        val token: SessionToken,
        val revision: Long,
        val persistent: Boolean
    ) : SessionPhase

    /**
     * [token] has ended. Its credentials and local state are being removed, [cleanupDone] holds the ids of the
     * cleanups that already succeeded.
     */
    data class Retiring(
        val token: SessionToken,
        val reason: RetireReason,
        val credentialsRemoved: Boolean,
        val cleanupDone: Set<String>
    ) : SessionPhase
}

interface SessionJournalStore {
    suspend fun read(): SessionJournal

    /**
     * Writes the whole journal atomically.
     */
    suspend fun write(journal: SessionJournal)
}
