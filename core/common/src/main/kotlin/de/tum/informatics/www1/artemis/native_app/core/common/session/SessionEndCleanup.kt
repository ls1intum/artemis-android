package de.tum.informatics.www1.artemis.native_app.core.common.session

/**
 * Removes the local state of an ended session. Implementations only use raw stores, DAOs and WorkManager, never
 * gated APIs, because they run while the [SessionGate] holds its transition lock.
 * A thrown exception marks the cleanup as failed, it is retried and finally replaced by [hardPurge].
 */
interface SessionEndCleanup {
    /**
     * Stable id, journaled once the cleanup succeeded.
     */
    val id: String

    /**
     * Cleanups run in ascending order.
     */
    val order: Int

    /**
     * @param authToken the credentials of [ended], or null if they were no longer available.
     */
    suspend fun onSessionEnded(ended: SessionToken, authToken: String?)

    /**
     * Removes all local state regardless of the session it belongs to, using local deletes only.
     */
    suspend fun hardPurge()
}

/**
 * Called when a session goes on without passing through a login screen.
 */
interface SessionRestoreHook {
    /**
     * Called once after the first start of this app version restored a session.
     */
    suspend fun onRestoredAfterBootstrap(snapshot: SessionSnapshot)

    /**
     * Called after a running session got new credentials, see [SessionGate.renew].
     */
    suspend fun onCredentialsRenewed(snapshot: SessionSnapshot)
}
