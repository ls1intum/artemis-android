package de.tum.informatics.www1.artemis.native_app.core.common.session

import androidx.work.Data
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Binds background work to the session that scheduled it: the input carries the [SessionToken] of its origin, and the
 * worker only runs for that session.
 */
object SessionWork {

    private const val KEY_SERVER_URL = "session_server_url"
    private const val KEY_LOGIN_NAME = "session_login_name"
    private const val KEY_GENERATION = "session_generation"

    /**
     * In a process started for the work, the session is restored asynchronously.
     */
    val SESSION_TIMEOUT: Duration = 10.seconds

    fun Data.Builder.putSessionToken(token: SessionToken): Data.Builder = this
        .putString(KEY_SERVER_URL, token.serverUrl)
        .putString(KEY_LOGIN_NAME, token.loginName)
        .putLong(KEY_GENERATION, token.generation)

    /**
     * @return the token of the session that scheduled the work, or null for work of older app versions.
     */
    fun readSessionToken(data: Data): SessionToken? {
        val serverUrl = data.getString(KEY_SERVER_URL) ?: return null
        val loginName = data.getString(KEY_LOGIN_NAME) ?: return null
        val generation = data.getLong(KEY_GENERATION, -1L)
        if (generation < 0L) return null
        return SessionToken(serverUrl, loginName, generation)
    }

    sealed interface Owner {
        /**
         * The session that scheduled the work is the admitted one, [snapshot] holds its credentials.
         */
        data class Current(val snapshot: SessionSnapshot) : Owner

        /**
         * The session is not restored yet, the work should be retried.
         */
        data object NotReady : Owner

        /**
         * The work belongs to no admitted session: it has no token, the user is logged out or another session is
         * active. Retrying would not help.
         */
        data object Foreign : Owner
    }

    /**
     * Waits up to [timeout] for the session and compares it with the token in [input].
     */
    suspend fun SessionGate.awaitOwner(input: Data, timeout: Duration = SESSION_TIMEOUT): Owner {
        val expected = readSessionToken(input) ?: return Owner.Foreign
        val result = withTimeoutOrNull(timeout) { Awaited(awaitSnapshot()) } ?: return Owner.NotReady
        val snapshot = result.snapshot ?: return Owner.Foreign
        return if (snapshot.token == expected) Owner.Current(snapshot) else Owner.Foreign
    }

    /**
     * Distinguishes "logged out" (null snapshot) from the timeout.
     */
    private class Awaited(val snapshot: SessionSnapshot?)
}
