package de.tum.informatics.www1.artemis.native_app.core.common.session

import kotlin.time.Instant

data class StoredCredentials(
    val jwt: String,
    val persistent: Boolean
) {
    override fun toString(): String = "StoredCredentials(persistent=$persistent)"
}

data class DecodedCredentials(
    val loginName: String,
    val expiresAt: Instant?
)

/**
 * Stores the credentials of the session. Only the [SessionGate] writes and removes them.
 */
interface SessionCredentialStore {
    suspend fun read(): StoredCredentials?

    /**
     * Stores [jwt] permanently if [persistent], otherwise only in memory. Replaces all previous credentials.
     */
    suspend fun write(jwt: String, persistent: Boolean)

    suspend fun remove()

    /**
     * @return the identity and expiry of [jwt], or null if it cannot be decoded.
     */
    fun decode(jwt: String): DecodedCredentials?
}

/**
 * What the [SessionGate] needs from the rest of the app. The lists are resolved on use, so that cleanups may depend on
 * services that themselves depend on the gate.
 */
interface SessionEnvironment {
    suspend fun currentServerUrl(): String

    fun cleanups(): List<SessionEndCleanup>

    fun restoreHooks(): List<SessionRestoreHook>
}
