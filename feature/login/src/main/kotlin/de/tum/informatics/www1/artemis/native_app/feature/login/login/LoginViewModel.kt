package de.tum.informatics.www1.artemis.native_app.feature.login.login

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import de.tum.informatics.www1.artemis.native_app.core.ui.serverUrlStateFlow
import de.tum.informatics.www1.artemis.native_app.feature.login.BaseAccountViewModel
import de.tum.informatics.www1.artemis.native_app.feature.login.service.AndroidCredentialService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.LoginMethod
import de.tum.informatics.www1.artemis.native_app.feature.login.service.LoginOptionsDto
import de.tum.informatics.www1.artemis.native_app.feature.login.service.oidc.OidcAuthService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.LoginService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.PasskeyLoginService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * View model to handle the login process.
 */
class LoginViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val accountService: AccountService,
    private val loginService: LoginService,
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val pushNotificationJobService: PushNotificationJobService,
    private val serverConfigurationService: ServerConfigurationService,
    serverProfileInfoService: ServerProfileInfoService,
    networkStatusProvider: NetworkStatusProvider,
    private val passkeyLoginService: PasskeyLoginService,
    private val oidcAuthService: OidcAuthService,
    private val androidCredentialService: AndroidCredentialService,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : BaseAccountViewModel(serverConfigurationService, networkStatusProvider, serverProfileInfoService) {

    companion object {
        private const val USERNAME_KEY = "username"
        private const val PASSWORD_KEY = "password"
        private const val REMEMBER_ME_KEY = "rememberMe"
        private const val USER_ACCEPTED_TERMS_KEY = "userAcceptedTerms"
        private const val AUTH_PHASE = "authPhase"
        private const val LOGIN_OPTIONS_KEY = "loginOptions"
    }

    val username: StateFlow<String> = savedStateHandle.getStateFlow(USERNAME_KEY, "")

    val password: StateFlow<String> = savedStateHandle.getStateFlow(PASSWORD_KEY, "")

    val rememberMe: StateFlow<Boolean> = savedStateHandle.getStateFlow(REMEMBER_ME_KEY, true)

    val authPhase: StateFlow<AuthPhase> = savedStateHandle.getStateFlow(AUTH_PHASE, AuthPhase.USERNAME)

    val hasUserAcceptedTerms: StateFlow<Boolean> =
        savedStateHandle.getStateFlow(USER_ACCEPTED_TERMS_KEY, false)

    val loginOptions: StateFlow<LoginOptionsDto?> = savedStateHandle.getStateFlow(LOGIN_OPTIONS_KEY, null)

    private val _singleSSOOption = MutableStateFlow<LoginOptionsDto?>(null)
    val singleSSOOption: StateFlow<LoginOptionsDto?> = _singleSSOOption.asStateFlow()

    // The running logins are kept here, so that their result is not lost if the activity is recreated.
    private val _loginJob = MutableStateFlow<Deferred<Boolean>?>(null)
    val loginJob: StateFlow<Deferred<Boolean>?> = _loginJob.asStateFlow()

    private val _passkeyLoginJob = MutableStateFlow<Deferred<PasskeyLoginResult>?>(null)
    val passkeyLoginJob: StateFlow<Deferred<PasskeyLoginResult>?> = _passkeyLoginJob.asStateFlow()

    private val _oidcLoginJob = MutableStateFlow<Deferred<Boolean>?>(null)
    val oidcLoginJob: StateFlow<Deferred<Boolean>?> = _oidcLoginJob.asStateFlow()

    val continueButtonEnabled: StateFlow<Boolean> = username
        .map { it.isNotBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val loginButtonEnabled: StateFlow<Boolean> =
        combine(
            username,
            password,
            hasUserAcceptedTerms,
            serverProfileInfo
        ) { username, password, userAcceptedTerms, serverProfileInfo ->
            val needsToAcceptTerms = when (serverProfileInfo) {
                is DataState.Success -> serverProfileInfo.data.needsToAcceptTerms
                // Not known yet, the credentials may have been restored before the profile info is loaded again.
                is DataState.Loading -> return@combine false
                is DataState.Failure -> false
            }
            username.isNotBlank() && password.isNotBlank() && (!needsToAcceptTerms || userAcceptedTerms)
        }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val serverUrl: StateFlow<String> = serverUrlStateFlow(serverConfigurationService)

    init {
        // reset the authentication phase if instance is changed
        viewModelScope.launch(coroutineContext) {
            serverConfigurationService.serverUrl
                .distinctUntilChanged()
                .drop(1)
                .collect {
                    resetToUsernamePhase()
                }
        }
        // if only one authentication options is enabled on instance -> skip USERNAME authentication phase
        viewModelScope.launch(coroutineContext) {
            serverProfileInfo.collect { dataState ->
                if (dataState is DataState.Success) {
                    val singleSso = determineSingleSSOOption(dataState.data)
                    _singleSSOOption.value = singleSso
                    if (singleSso != null) {
                        updateLoginOptions(singleSso)
                        updateAuthPhase(AuthPhase.CREDENTIALS)
                    }
                }
            }
        }
        // listen for OIDC code to be extracted and start code exchange routine
        viewModelScope.launch(coroutineContext) {
            oidcAuthService.authCodeFlow.collect { code ->
                _oidcLoginJob.value = handleOidcCallback(code)
            }
        }
    }

    private fun determineSingleSSOOption(profile: ProfileInfo): LoginOptionsDto? {
        if (!profile.isPasswordLoginDisabled) return null

        val hasSaml2 = profile.saml2 != null || profile.activeProfiles.contains("saml2")
        val hasOidc = profile.oidc != null || profile.activeProfiles.contains("oidc")

        return when {
            hasSaml2 && !hasOidc -> {
                val label = profile.saml2?.buttonLabel ?: profile.saml2?.identityProviderName
                LoginOptionsDto(LoginMethod.SAML2, label)
            }
            hasOidc && !hasSaml2 -> {
                val label = profile.oidc?.buttonLabel ?: profile.oidc?.clientName
                LoginOptionsDto(LoginMethod.OIDC, label)
            }
            else -> null
        }
    }

    fun updateUsername(newUsername: String) {
        savedStateHandle[USERNAME_KEY] = newUsername
    }

    fun updatePassword(newPassword: String) {
        savedStateHandle[PASSWORD_KEY] = newPassword
    }

    fun updateRememberMe(newRememberMe: Boolean) {
        savedStateHandle[REMEMBER_ME_KEY] = newRememberMe
    }

    fun updateAuthPhase(newAuthPhase: AuthPhase){
        savedStateHandle[AUTH_PHASE] = newAuthPhase
    }

    fun updateUserAcceptedTerms(newUserAcceptedTerms: Boolean) {
        savedStateHandle[USER_ACCEPTED_TERMS_KEY] = newUserAcceptedTerms
    }

    private fun updateLoginOptions(newLoginOptions: LoginOptionsDto?) {
        savedStateHandle[LOGIN_OPTIONS_KEY] = newLoginOptions
    }

    fun fetchLoginOptions(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val serverUrlVal = serverUrl.value
            val usernameVal = username.first().trim()
            if (usernameVal.isBlank()) return@async false
            when (val response = loginService.fetchLoginOptions(usernameVal, serverUrlVal)) {
                is NetworkResponse.Response -> {
                    android.util.Log.d("LoginViewModel", "Fetched login options: ${response.data}")
                    updateLoginOptions(response.data)
                    updateAuthPhase(AuthPhase.CREDENTIALS)
                    return@async true
                }

                is NetworkResponse.Failure -> {
                    android.util.Log.w(
                        "LoginViewModel",
                        "fetchLoginOptions failed, applying fallback",
                        response.exception
                    )
                    // fallback for instances that do not have /login-options integrated yet (404)
                    val profile = serverProfileInfo.value
                    val isPasswordDisabled =
                        profile is DataState.Success && profile.data.isPasswordLoginDisabled
                    // default fallback is a password option, but if this is disabled -> show saml2 for compatibility
                    val fallbackMethod =
                        if (isPasswordDisabled) LoginMethod.SAML2 else LoginMethod.PASSWORD
                    val idpLabel =
                        (profile as? DataState.Success)?.data?.saml2?.identityProviderName

                    updateLoginOptions(LoginOptionsDto(fallbackMethod, idpLabel))
                    updateAuthPhase(AuthPhase.CREDENTIALS)
                    return@async true
                }
            }
        }
    }

    fun resetToUsernamePhase() {
        updateAuthPhase(AuthPhase.USERNAME)
        updateLoginOptions(null)
        updatePassword("")
    }

    fun login(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val serverUrl = serverUrl.value
            val rememberMe = rememberMe.first()

            loginService.loginWithCredentials(
                username.first().trim(),
                password.first(),
                rememberMe,
                serverUrl
            )
                .bind { startSession(it.idToken, rememberMe, serverUrl) }
                .or(false)
        }.also { _loginJob.value = it }
    }

    fun clearLoginJob() {
        _loginJob.value = null
    }

    fun loginWithPasskey(): Deferred<PasskeyLoginResult> {
        return viewModelScope.async(coroutineContext) {
            val serverUrl = serverUrl.value

            // Get challenge from server
            val challengeResponse = passkeyLoginService.getAuthenticationOptions()
            if (challengeResponse is NetworkResponse.Failure) {
                return@async PasskeyLoginResult.FAILED
            }

            // Use passkey to create response
            val authenticationOptionsResponse = (challengeResponse as NetworkResponse.Response).data
            val result = androidCredentialService.signIn(authenticationOptionsResponse)
            if (result is AndroidCredentialService.SignInResult.NoCredential) {
                return@async PasskeyLoginResult.NO_PASSKEY
            }
            if (result is AndroidCredentialService.SignInResult.Cancelled) {
                return@async PasskeyLoginResult.CANCELLED
            }
            if (result is AndroidCredentialService.SignInResult.Failure) {
                return@async PasskeyLoginResult.FAILED
            }

            // Send response to server
            val publicKeyCredentialResponseJson = (result as AndroidCredentialService.SignInResult.WithPasskey).responseJson
            passkeyLoginService
                .loginWithPasskey(publicKeyCredentialResponseJson)
                .bind {
                    if (startSession(it.idToken, rememberMe = true, serverUrl)) PasskeyLoginResult.LOGGED_IN
                    else PasskeyLoginResult.FAILED
                }
                .or(PasskeyLoginResult.FAILED)

//            serverResponse.bind { it.authenticated }.or(false)
        }.also { _passkeyLoginJob.value = it }
    }

    fun clearPasskeyLoginJob() {
        _passkeyLoginJob.value = null
    }

    /**
     * The user is logged in even if this device cannot be registered for push notifications. The registration is then
     * repeated in the background, because push notifications stay enabled on this device.
     * @return false if the session could not be started, the login fails then.
     */
    private suspend fun startSession(idToken: String, rememberMe: Boolean, serverUrl: String): Boolean {
        val hasToRegisterForPushNotifications =
            pushNotificationConfigurationService.getArePushNotificationsEnabledFlow(serverUrl)
                .first()

        val isRegistrationMissing = hasToRegisterForPushNotifications &&
                pushNotificationConfigurationService.updateArePushNotificationEnabled(
                    true,
                    serverUrl,
                    idToken
                ) != PushNotificationUpdateResult.Successful

        val isSessionStarted = accountService.storeAccessToken(idToken, rememberMe)

        if (isSessionStarted && isRegistrationMissing) {
            pushNotificationJobService.scheduleUploadPushNotificationDeviceConfigurationToServer()
        }

        return isSessionStarted
    }

    // Start the oidc authentication flow
    fun loginWithOidc() {
        oidcAuthService.launchOidcFlow(
            serverUrl = serverUrl.value,
            rememberMe = rememberMe.value
        )
    }

    // extract code after successful oidc authentication by IdP
    fun handleOidcCallback(code: String): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val serverUrlVal = serverUrl.value
            val rememberMeVal = rememberMe.first()
            val verifier = oidcAuthService.getAndClearCodeVerifier() ?: return@async false

            loginService.exchangeCodeForJwtToken(code, verifier, serverUrlVal)
                .bind { startSession(it.idToken, rememberMeVal, serverUrlVal) }
                .or(false)
        }
    }

    fun clearOidcLoginJob() {
        _oidcLoginJob.value = null
    }
}
