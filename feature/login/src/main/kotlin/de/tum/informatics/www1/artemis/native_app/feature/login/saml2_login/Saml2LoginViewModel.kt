package de.tum.informatics.www1.artemis.native_app.feature.login.saml2_login

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.ReloadableViewModel
import de.tum.informatics.www1.artemis.native_app.core.ui.serverUrlStateFlow
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.LoginService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.http.setCookie
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart

class Saml2LoginViewModel(
    private val rememberMe: Boolean,
    serverConfigurationService: ServerConfigurationService,
    networkStatusProvider: NetworkStatusProvider,
    loginService: LoginService,
    private val accountService: AccountService,
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val pushNotificationJobService: PushNotificationJobService
) : ReloadableViewModel() {

    // The cookies of each sign-in the user has finished on the login page.
    private val finishedSignIns = MutableSharedFlow<String>(extraBufferCapacity = 1)

    @OptIn(ExperimentalCoroutinesApi::class)
    val saml2LoginResponse: StateFlow<DataState<Saml2LoginResponse>> =
        // Starting over for each server keeps the cookies from being sent to another one.
        serverConfigurationService.serverUrl.flatMapLatest { serverUrl ->
            merge(
                requestReload.onStart { emit(Unit) }.map { null },
                finishedSignIns
            ).flatMapLatest { sessionCookies ->
                retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                    loginService.loginSaml2(rememberMe, serverUrl, sessionCookies)
                }.buffer().map { responseDataState ->
                    // Outside of the retry, so that a changed connectivity neither interrupts nor repeats the session start.
                    // The buffer lets the request end independently of it.
                    responseDataState.bind { response ->
                        val jwt = response.setCookie().firstOrNull { it.name == "jwt" }?.value
                        when {
                            // Without a started session the user is not logged in, which is reported as an error.
                            response.status.isSuccess() && jwt != null &&
                                    startSession(jwt, serverUrl) -> Saml2LoginResponse.Success

                            // After a finished sign-in this is an error, asking again would lead to the same answer.
                            response.status == HttpStatusCode.Unauthorized && sessionCookies == null ->
                                Saml2LoginResponse.SignInRequired

                            else -> {
                                val errorHeader = response.headers["X-artemisApp-error"].orEmpty()
                                Saml2LoginResponse.Error(response.status.value, errorHeader)
                            }
                        }
                    }
                }
            }
        }
            .stateIn(viewModelScope, SharingStarted.Eagerly)

    val serverUrl: StateFlow<String> = serverUrlStateFlow(serverConfigurationService)

    /**
     * Signing out removed the registration of this device for push notifications. If they are still enabled, the device
     * is registered again in the background, so that the user is logged in even if that is not possible yet.
     * @return false if the session could not be started.
     */
    private suspend fun startSession(jwt: String, serverUrl: String): Boolean {
        val hasToRegisterForPushNotifications =
            pushNotificationConfigurationService.getArePushNotificationsEnabledFlow(serverUrl).first()

        val isSessionStarted = accountService.storeAccessToken(jwt, rememberMe)

        if (isSessionStarted && hasToRegisterForPushNotifications) {
            pushNotificationJobService.scheduleUploadPushNotificationDeviceConfigurationToServer()
        }

        return isSessionStarted
    }

    fun onSignInFinished(sessionCookies: String) {
        finishedSignIns.tryEmit(sessionCookies)
    }

    sealed interface Saml2LoginResponse {
        data object Success : Saml2LoginResponse

        /**
         * The user has to sign in on the login page of the identity provider.
         */
        data object SignInRequired : Saml2LoginResponse

        data class Error(val statusCode: Int, val errorHeader: String) : Saml2LoginResponse
    }
}