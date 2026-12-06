package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * The only place that registers this device for push notifications or unregisters it on an opt-out. All of this
 * runs under `registrationMutex`, the lock order is registrationMutex -> the gate's commit lock. The coordinator never
 * starts a session transition while holding registrationMutex, and session transitions never take it.
 *
 * Every operation runs in the coordinator's own scope: a caller that is cancelled stops waiting, but the operation,
 * and with it registrationMutex, is only released once every firebase task it started has completed. Firebase token
 * mutations are journaled before they start ([PushTokenJournal.writeTokenMutation]), so that an interrupted mutation
 * is finished before any later registration is accepted.
 */
class PushRegistrationCoordinator internal constructor(
    private val sessionGate: SessionGate,
    private val configurationService: PushNotificationConfigurationService,
    private val notificationSettingsService: NotificationSettingsService,
    private val jobService: PushNotificationJobService,
    private val tokenJournal: PushTokenJournal,
    private val firebase: FirebaseTokenOperations,
    private val appVersionProvider: AppVersionProvider,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) : SessionRestoreHook {

    private companion object {
        private const val TAG = "PushRegistrationCoord"
    }

    enum class Result {
        REGISTERED,

        /**
         * Push notifications are disabled for the server of the session, nothing was registered.
         */
        NOT_ENABLED,

        /**
         * The session ended or its credentials changed, nothing was committed.
         */
        STALE,

        /**
         * Firebase failed, or an interrupted token mutation could not be finished.
         */
        FIREBASE_FAILED,

        NETWORK_FAILED
    }

    private val registrationMutex = Mutex()

    /**
     * Registers the admitted session [snapshot] if push notifications are enabled for its server.
     */
    suspend fun registerIfEnabled(snapshot: SessionSnapshot): Result = owned {
        registerLocked(snapshot, allowProvisional = false, requireEnabled = true, markEnabled = false)
    }

    /**
     * Registers the admitted session [snapshot] and, on success, enables push notifications for its server.
     */
    suspend fun enable(snapshot: SessionSnapshot): Result = owned {
        registerLocked(snapshot, allowProvisional = false, requireEnabled = false, markEnabled = true)
    }

    /**
     * Registers the provisional login [attempt]. Its result only commits while the attempt is still open.
     */
    internal suspend fun register(attempt: SessionGate.Attempt): Result = owned {
        registerLocked(attempt.snapshot, allowProvisional = true, requireEnabled = false, markEnabled = false)
    }

    /**
     * Starts the session of a login that has to register for push notifications: the session is only admitted once
     * the registration succeeded, otherwise the login fails and the session is ended.
     * @return whether the session was admitted.
     */
    suspend fun startSessionWithRegistration(serverUrl: String, jwt: String, persistent: Boolean): Boolean {
        val attempt = try {
            sessionGate.beginProvisional(serverUrl, jwt, persistent)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not start the session", e)
            return false
        }

        val isRegistered = try {
            register(attempt) == Result.REGISTERED
        } catch (e: CancellationException) {
            withContext(NonCancellable) { abortQuietly(attempt) }
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not register for push notifications", e)
            false
        }

        val isAdmitted = isRegistered && try {
            attempt.commit()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not admit the session", e)
            false
        }
        if (!isAdmitted) abortQuietly(attempt)
        return isAdmitted
    }

    /**
     * Disables push notifications for the server of [snapshot]: the preference is persisted as disabled first, then
     * the firebase token and installation are deleted and the registration is removed from the server.
     * @return false if the session is stale or the deletion failed. A failed deletion is finished before the next
     * registration.
     */
    suspend fun disable(snapshot: SessionSnapshot): Boolean = owned {
        disableLocked(snapshot)
    }

    /**
     * Firebase issued a new token. Requests a registration through the upload work, which waits for the session (in a
     * process started by firebase it is still being restored) and registers only if push notifications are enabled.
     */
    fun onNewToken() {
        jobService.scheduleUploadPushNotificationDeviceConfigurationToServer()
    }

    /**
     * Called by the gate after its transition lock was released: the restored session never passed through the login.
     */
    override suspend fun onRestoredAfterBootstrap(snapshot: SessionSnapshot) {
        if (configurationService.getArePushNotificationsEnabledFlow(snapshot.token.serverUrl).first()) {
            // The upload work registers through registerIfEnabled.
            jobService.scheduleUploadPushNotificationDeviceConfigurationToServer()
        }
    }

    /**
     * Finishes a firebase token mutation that was interrupted by a process death.
     */
    fun recoverOnStartup() {
        scope.launch {
            // An interrupted opt-out needs the restored session for its unsubscribe, so the gate recovers first.
            sessionGate.awaitSnapshot()
            registrationMutex.withLock { recoverLocked(available = null) }
        }
    }

    /**
     * Runs [block] under registrationMutex in the coordinator's scope, so that the caller's cancellation cannot
     * interrupt it.
     */
    private suspend fun <T> owned(block: suspend () -> T): T =
        scope.async { registrationMutex.withLock { block() } }.await()

    private suspend fun registerLocked(
        snapshot: SessionSnapshot,
        allowProvisional: Boolean,
        requireEnabled: Boolean,
        markEnabled: Boolean
    ): Result {
        if (!recoverLocked(snapshot)) return Result.FIREBASE_FAILED
        if (!isCurrent(snapshot, allowProvisional)) return Result.STALE

        val serverUrl = snapshot.token.serverUrl
        if (requireEnabled && !configurationService.getArePushNotificationsEnabledFlow(serverUrl).first()) {
            return Result.NOT_ENABLED
        }

        val prevIsAutoInitEnabled = firebase.isAutoInitEnabled
        // Generated tokens are uploaded to Google automatically, this is persisted among app restarts.
        firebase.isAutoInitEnabled = true

        val result = try {
            uploadLocked(snapshot, allowProvisional, markEnabled)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Something went wrong while getting or rotating the firebase token", e)
            Result.FIREBASE_FAILED
        }

        if (result != Result.REGISTERED) firebase.isAutoInitEnabled = prevIsAutoInitEnabled
        return result
    }

    private suspend fun uploadLocked(
        snapshot: SessionSnapshot,
        allowProvisional: Boolean,
        markEnabled: Boolean
    ): Result {
        var firebaseToken = firebase.getToken()
        if (mayStillBeUnregistered(hashFirebaseToken(firebaseToken))) {
            if (!isCurrent(snapshot, allowProvisional)) return Result.STALE
            firebaseToken = rotateLocked(firebaseToken) ?: return Result.FIREBASE_FAILED
        }

        // Stored atomically with the session check and before the upload: a retirement either happens before (and
        // nothing is uploaded) or its cleanup sees this token and unregisters it, whatever the upload's outcome.
        sessionGate.commitIfCurrent(
            token = snapshot.token,
            revision = snapshot.revision,
            allowProvisional = allowProvisional
        ) {
            configurationService.storeFirebaseToken(firebaseToken)
        } ?: return Result.STALE

        val response = notificationSettingsService.uploadPushNotificationDeviceConfigurationsToServer(
            serverUrl = snapshot.token.serverUrl,
            authToken = snapshot.authToken,
            firebaseToken = firebaseToken,
            appVersion = appVersionProvider.appVersion.normalized
        )
        val secretKey = when (response) {
            is NetworkResponse.Failure -> {
                // The server may have registered the token anyway, the next registration does not reuse it.
                tokenJournal.markTainted(hashFirebaseToken(firebaseToken))
                if (!isCurrent(snapshot, allowProvisional)) {
                    // The upload may have landed after the unsubscribe of the session's cleanup.
                    scheduleUnsubscribe(snapshot, firebaseToken, UUID.randomUUID().toString())
                }
                return Result.NETWORK_FAILED
            }
            is NetworkResponse.Response -> response.data
        }

        val committed = sessionGate.commitIfCurrent(
            token = snapshot.token,
            revision = snapshot.revision,
            allowProvisional = allowProvisional
        ) {
            configurationService.storeAESKey(secretKey)
            if (markEnabled) {
                configurationService.setArePushNotificationsEnabled(snapshot.token.serverUrl, true)
            }
        }
        if (committed == null) {
            // The session ended during the upload: its cleanup may have missed this registration.
            scheduleUnsubscribe(snapshot, firebaseToken, UUID.randomUUID().toString())
            return Result.STALE
        }
        return Result.REGISTERED
    }

    /**
     * Replaces [oldToken], whose registration the server may still remove later, by a new token.
     * @return the new token, or null if firebase returned a token that cannot be used either.
     */
    private suspend fun rotateLocked(oldToken: String): String? {
        val oldTokenHash = hashFirebaseToken(oldToken)
        tokenJournal.writeTokenMutation(
            TokenMutation(
                type = TokenMutation.Type.ROTATE,
                oldTokenHash = oldTokenHash,
                serverUrl = null,
                loginName = null,
                operationId = UUID.randomUUID().toString()
            )
        )
        firebase.deleteToken()
        val newToken = firebase.getToken()
        tokenJournal.clearTokenMutation()

        val newTokenHash = hashFirebaseToken(newToken)
        if (newTokenHash == oldTokenHash || mayStillBeUnregistered(newTokenHash)) {
            Log.e(TAG, "Firebase did not issue a usable token")
            return null
        }
        return newToken
    }

    private suspend fun disableLocked(snapshot: SessionSnapshot): Boolean {
        if (!recoverLocked(snapshot)) return false
        // Only the coordinator changes the stored token, and it holds registrationMutex.
        val mutation = TokenMutation(
            type = TokenMutation.Type.OPT_OUT,
            oldTokenHash = configurationService.firebaseToken.first()?.let(::hashFirebaseToken),
            serverUrl = snapshot.token.serverUrl,
            loginName = snapshot.token.loginName,
            operationId = UUID.randomUUID().toString()
        )
        // Write-ahead, atomically with the session check: from here on the opt-out is finished even after a process
        // death, and no registration is accepted before. The preference is written right after the record, before
        // firebase is touched.
        sessionGate.commitIfCurrent(snapshot.token, snapshot.revision) {
            tokenJournal.writeTokenMutation(mutation)
        } ?: return false

        return try {
            completeOptOutLocked(mutation, snapshot)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Something went wrong while deleting token and installation", e)
            false
        }
    }

    /**
     * Persists the opt-out preference first, then deletes token and installation and unregisters the device if
     * [credentials] of the user who opted out are available, otherwise the token is tainted. Idempotent, so that
     * recovery can run it again after an interruption at any point.
     */
    private suspend fun completeOptOutLocked(mutation: TokenMutation, credentials: SessionSnapshot?) {
        val serverUrl = checkNotNull(mutation.serverUrl)
        configurationService.setArePushNotificationsEnabled(serverUrl, false)
        firebase.isAutoInitEnabled = false

        if (mutation.oldTokenHash != null) {
            firebase.deleteToken()
            firebase.deleteInstallation()

            val storedToken = configurationService.firebaseToken.first()
            if (storedToken != null && hashFirebaseToken(storedToken) == mutation.oldTokenHash) {
                if (credentials != null && credentials.belongsTo(mutation)) {
                    scheduleUnsubscribe(credentials, storedToken, mutation.operationId)
                } else {
                    // The registration cannot be removed from the server, the token is deleted anyway.
                    tokenJournal.markTainted(mutation.oldTokenHash)
                }
                configurationService.storeFirebaseToken(null)
            }
        }

        tokenJournal.clearTokenMutation()
    }

    /**
     * Finishes an interrupted token mutation. [available] is the session of the current call, used for the
     * unsubscribe of an interrupted opt-out of its server.
     * @return false if the mutation could not be finished, no registration is accepted then.
     */
    private suspend fun recoverLocked(available: SessionSnapshot?): Boolean {
        return try {
            val mutation = tokenJournal.tokenMutation() ?: return true
            when (mutation.type) {
                TokenMutation.Type.ROTATE -> {
                    if (hashFirebaseToken(firebase.getToken()) == mutation.oldTokenHash) {
                        firebase.deleteToken()
                        firebase.getToken()
                    }
                    tokenJournal.clearTokenMutation()
                }

                TokenMutation.Type.OPT_OUT -> {
                    val credentials = listOfNotNull(available, sessionGate.currentSnapshot())
                        .firstOrNull { it.belongsTo(mutation) }
                    completeOptOutLocked(mutation, credentials)
                }
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not finish an interrupted firebase token mutation", e)
            false
        }
    }

    /**
     * The operation id is journaled before the work is enqueued, so that the token counts as possibly unregistered
     * even if the process dies in between.
     */
    private suspend fun scheduleUnsubscribe(credentials: SessionSnapshot, firebaseToken: String, operationId: String) {
        tokenJournal.recordOutstandingUnsubscribe(hashFirebaseToken(firebaseToken), operationId)
        jobService.scheduleUnsubscribeFromNotifications(
            serverUrl = credentials.token.serverUrl,
            loginName = credentials.token.loginName,
            authToken = credentials.authToken,
            firebaseToken = firebaseToken,
            operationId = operationId
        )
    }

    private fun SessionSnapshot.belongsTo(mutation: TokenMutation): Boolean =
        token.serverUrl == mutation.serverUrl && token.loginName == mutation.loginName

    private suspend fun mayStillBeUnregistered(tokenHash: String): Boolean =
        tokenJournal.outstandingUnsubscribes()[tokenHash].orEmpty().isNotEmpty() ||
                tokenHash in tokenJournal.taintedTokenHashes()

    private fun isCurrent(snapshot: SessionSnapshot, allowProvisional: Boolean): Boolean =
        sessionGate.isCurrent(snapshot.token, snapshot.revision, allowProvisional)

    private suspend fun abortQuietly(attempt: SessionGate.Attempt) {
        try {
            attempt.abort()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not end the aborted session", e)
        }
    }
}
