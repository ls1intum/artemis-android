package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.session.RetireReason
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRenewedListener
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The authentication data is derived from the [SessionGate], which also stores and removes the JWT.
 */
internal class AccountServiceImpl(
    private val sessionGate: SessionGate,
    private val serverConfigurationService: ServerConfigurationService
) : AccountService, SessionRejectedListener, SessionRenewedListener {

    private companion object {
        private const val TAG = "AccountServiceImpl"
    }

    override val authenticationData: Flow<AccountService.AuthenticationData> = sessionGate.sessions
        .map { snapshot ->
            if (snapshot == null) {
                AccountService.AuthenticationData.NotLoggedIn
            } else {
                AccountService.AuthenticationData.LoggedIn(
                    authToken = snapshot.authToken,
                    username = snapshot.token.loginName
                )
            }
        }
        .distinctUntilChanged()

    override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean): Boolean {
        return try {
            sessionGate.begin(
                serverUrl = serverConfigurationService.serverUrl.first(),
                jwt = jwt,
                persistent = rememberMe
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not start the session", e)
            false
        }
    }

    override suspend fun logout() {
        val snapshot = sessionGate.currentSnapshot() ?: return
        try {
            sessionGate.retire(snapshot.token, null, RetireReason.LOGOUT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Could not end the session", e)
        }
    }

    /**
     * Only the session whose current credentials were rejected is ended. Other requests with the same credentials are
     * rejected as well, but by then the session is gone, and the credentials of a new login are left alone.
     */
    override suspend fun onSessionRejected(requestUrl: Url, rejectedToken: String) {
        val snapshot = currentSnapshotOf(requestUrl, rejectedToken) ?: return

        Log.i(TAG, "The server rejected the credentials of the session, ending it")
        sessionGate.retire(snapshot.token, snapshot.revision, RetireReason.REJECTED)
    }

    override suspend fun onSessionRenewed(requestUrl: Url, sentToken: String, renewedToken: String) {
        val snapshot = currentSnapshotOf(requestUrl, sentToken) ?: return
        sessionGate.renew(snapshot, renewedToken)
    }

    /**
     * The current session, if the request went to its server and carried its current credentials.
     */
    private fun currentSnapshotOf(requestUrl: Url, sentToken: String): SessionSnapshot? =
        sessionGate.currentSnapshot()?.takeIf {
            it.authToken == sentToken && requestUrl.hasOriginOf(it.token.serverUrl)
        }

    private fun Url.hasOriginOf(serverUrl: String): Boolean {
        val server = runCatching { Url(serverUrl) }.getOrNull() ?: return false
        return protocol.name == server.protocol.name &&
                host.equals(server.host, ignoreCase = true) &&
                port == server.port
    }
}
