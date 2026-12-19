package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import android.content.Context
import android.util.Log
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.auth0.android.jwt.DecodeException
import com.auth0.android.jwt.JWT
import de.tum.informatics.www1.artemis.native_app.core.data.cookieAuth
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import io.ktor.client.plugins.expectSuccess
import io.ktor.client.request.post
import io.ktor.http.Url
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.toKotlinInstant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds

@OptIn(DelicateCoroutinesApi::class)
internal class AccountServiceImpl(
    private val context: Context,
    private val serverConfigurationService: ServerConfigurationService,
    private val ktorProvider: KtorProvider,
    private val serverLogoutTimeout: Duration = 3.seconds
) : AccountService, SessionRejectedListener {

    companion object {
        private const val TAG = "AccountServiceImpl"

        private val JWT_KEY = stringPreferencesKey("jwt")
    }

    private val Context.accountSettingsStore by preferencesDataStore("account_settings")

    /**
     * Only set if the user logged in without remember me.
     */
    private val inMemoryJWT = MutableStateFlow<String?>(null)

    /** Serializes deciding whether a rejected token is still the current one and deleting it. */
    private val sessionMutex = Mutex()

    override val authenticationData: Flow<AccountService.AuthenticationData> =
        combine(
            context.accountSettingsStore.data.map { it[JWT_KEY] },
            inMemoryJWT
        ) { storedJWT: String?, inMemoryJWT ->
            //The inMemoryJWT is always preferred
            (inMemoryJWT ?: storedJWT)
        }
            .transformLatest { key ->
                val jwt = try {
                    key?.let { JWT(it) }
                } catch (e: DecodeException) {
                    null
                }

                if (key != null && jwt != null && isKeyValid(jwt)) {
                    val username = jwt.subject.orEmpty()

                    emit(
                        AccountService.AuthenticationData.LoggedIn(
                            authToken = key,
                            username = username
                        )
                    )

                    // Wait till the expiration and the emit that the user is no longer logged in.
                    val expirationInstant = jwt.expiresAt?.toInstant()?.toKotlinInstant()
                    if (expirationInstant != null) {
                        val withTolerance = expirationInstant - 1.hours
                        val waitDuration: Duration = withTolerance - Clock.System.now()
                        delay(waitDuration)

                        emit(AccountService.AuthenticationData.NotLoggedIn)
                    }
                } else {
                    emit(AccountService.AuthenticationData.NotLoggedIn)
                }
            }
            .shareIn(
                GlobalScope,
                started = SharingStarted.Eagerly,
                replay = 1
            )

    override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) {
        //either store the token permanently, or just cache it in memory.
        if (rememberMe) {
            context.accountSettingsStore.edit { data ->
                data[JWT_KEY] = jwt
            }
        } else {
            inMemoryJWT.value = jwt
        }
    }

    /**
     * Makes the server end the session of the stored token, then deletes the token. The server call is
     * best effort and short ([serverLogoutTimeout]): whether it fails or times out, the token is deleted
     * anyway.
     */
    override suspend fun logout() {
        try {
            currentToken()?.let { logoutOnServer(it) }
        } finally {
            // Also when the caller is cancelled in the meantime, e.g. because a screen is left.
            withContext(NonCancellable) { clearToken() }
        }
    }

    /**
     * Another request with the same token in flight is rejected as well, but by then the token is gone
     * and the check for the current token fails. So this reacts once per token, and a token that was
     * replaced by a new login in the meantime is left alone.
     */
    override suspend fun onSessionRejected(requestUrl: Url, rejectedToken: String) {
        val serverUrl = serverConfigurationService.serverUrl.first()
        if (!requestUrl.hasOriginOf(serverUrl)) return

        // The state flow of the token must change even if the caller is cancelled by that very change.
        withContext(NonCancellable) {
            sessionMutex.withLock {
                if (currentToken() == rejectedToken) {
                    Log.i(TAG, "The server rejected the session token. Signing out locally.")
                    clearToken()
                }
            }
        }
    }

    private suspend fun currentToken(): String? =
        inMemoryJWT.value ?: context.accountSettingsStore.data.first()[JWT_KEY]

    private suspend fun clearToken() {
        inMemoryJWT.value = null

        context.accountSettingsStore.edit { data ->
            data.remove(JWT_KEY)
        }
    }

    private suspend fun logoutOnServer(token: String) {
        try {
            val finished = withTimeoutOrNull(serverLogoutTimeout) {
                val serverUrl = serverConfigurationService.serverUrl.first()
                ktorProvider.ktorClient.post(serverUrl) {
                    url {
                        appendPathSegments(*Api.Core.Public.path, "logout")
                    }
                    cookieAuth(token)
                    // Whatever the server answers, we sign out.
                    expectSuccess = false
                }
            }
            if (finished == null) Log.w(TAG, "The server did not answer the logout in time")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "The logout on the server failed", e)
        }
    }

    private fun Url.hasOriginOf(serverUrl: String): Boolean {
        val server = runCatching { Url(serverUrl) }.getOrNull() ?: return false
        return protocol.name == server.protocol.name &&
                host.equals(server.host, ignoreCase = true) &&
                port == server.port
    }

    private fun isKeyValid(jwt: JWT): Boolean {
        val expiresAt = jwt.expiresAt?.toInstant()?.toKotlinInstant() ?: return true

        val remainingValidDuration = expiresAt - Clock.System.now()
        return remainingValidDuration > 5.days
    }
}