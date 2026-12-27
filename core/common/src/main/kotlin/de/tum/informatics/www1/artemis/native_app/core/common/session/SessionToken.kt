package de.tum.informatics.www1.artemis.native_app.core.common.session

/**
 * Identifies one login session. A new login of another identity increases the generation, a token refresh of the
 * same identity keeps it. Everything that belongs to a session captures its token where it originates and commits
 * local results only through [SessionGate.commitIfCurrent].
 */
data class SessionToken(
    val serverUrl: String,
    val loginName: String,
    val generation: Long
)

/**
 * Coherent credentials of a session: the token, the revision of its credentials and the credentials themselves.
 */
data class SessionSnapshot(
    val token: SessionToken,
    val revision: Long,
    val authToken: String
) {
    override fun toString(): String = "SessionSnapshot(token=$token, revision=$revision)"
}

enum class RetireReason {
    LOGOUT,
    EXPIRED,
    SERVER_CHANGED,
    REPLACED,
    LOGIN_ABORTED,
    INTERRUPTED_START,
    CREDENTIALS_LOST,

    /**
     * The server no longer accepts the credentials.
     */
    REJECTED
}

enum class RetireResult {
    /**
     * The session was ended and all its local state was removed.
     */
    RETIRED,

    /**
     * The targeted session or credential revision is no longer the current one, nothing happened.
     */
    NOT_CURRENT,

    /**
     * The session was ended, but removing its credentials or its local state failed. No session is admitted until
     * the retirement could be finished.
     */
    BLOCKED
}

/**
 * Thrown when a new session cannot be admitted because the local state of an ended session could not be removed.
 */
class SessionAdmissionBlockedException : IllegalStateException("The previous session could not be cleaned up")
