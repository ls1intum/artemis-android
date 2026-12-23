package de.tum.informatics.www1.artemis.native_app.core.datastore

import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService.AuthenticationData.LoggedIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService.AuthenticationData.NotLoggedIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Service that provides data about the users login status.
 */
interface AccountService {

    /**
     * The latest authentication data. Flow emits a new element whenever the login status of the user changes.
     */
    val authenticationData: Flow<AuthenticationData>

    /**
     * Can either be [LoggedIn] or [NotLoggedIn].
     */
    sealed class AuthenticationData {
        abstract val authToken: String

        data object NotLoggedIn : AuthenticationData() {
            override val authToken: String = ""
        }

        data class LoggedIn(override val authToken: String, val username: String) : AuthenticationData()
    }

    /**
     * Starts the session of the given access token, stored permanently if [rememberMe] is set.
     * @return false if the session could not be started, e.g. because the previous session could not be cleaned up.
     */
    suspend fun storeAccessToken(jwt: String, rememberMe: Boolean): Boolean

    data class LoginResponse(val isSuccessful: Boolean)

    /**
     * Ends the session: deletes the JWT and all local state of the account. The server is told in the background, also
     * later if it cannot be reached now. A caller that is cancelled in the meantime does not interrupt this.
     */
    suspend fun logout()
}

val AccountService.authToken: Flow<String>
    get() = authenticationData.map {
        when (it) {
            is LoggedIn -> it.authToken
            NotLoggedIn -> ""
        }
    }.distinctUntilChanged()

val AccountService.AuthenticationData.isLoggedIn: Boolean
    get() = this is LoggedIn