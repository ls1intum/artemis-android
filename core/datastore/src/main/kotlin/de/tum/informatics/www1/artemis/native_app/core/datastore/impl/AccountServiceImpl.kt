package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.common.session.RetireReason
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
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
) : AccountService {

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
}
