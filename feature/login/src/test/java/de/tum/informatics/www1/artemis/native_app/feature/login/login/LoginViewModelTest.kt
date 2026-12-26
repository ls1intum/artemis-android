package de.tum.informatics.www1.artemis.native_app.feature.login.login

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.login.service.AndroidCredentialService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.AndroidCredentialService.SignInResult
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.LoginService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.LoginService.LoginResponse
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.PasskeyLoginService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.oidc.OidcAuthService
import de.tum.informatics.www1.artemis.native_app.feature.login.test.DefaultLoginService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.crypto.SecretKey
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LoginViewModelTest {

    private val storedTokens = mutableListOf<String>()
    private var canStartSession = true

    private var arePushNotificationsEnabled = false
    private var isPushRegistrationSuccessful = true
    private val registeredTokens = mutableListOf<String>()

    // The stored tokens at the time of each scheduled registration, which needs the session.
    private val scheduledRegistrations = mutableListOf<List<String>>()

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a device without a passkey does not log in`() = runTest {
        val viewModel = createViewModel(SignInResult.NoCredential)

        assertEquals(PasskeyLoginResult.NO_PASSKEY, viewModel.loginWithPasskey().await())
        assertEquals(emptyList(), storedTokens)
    }

    @Test
    fun `a passkey logs in`() = runTest {
        val viewModel = createViewModel(SignInResult.WithPasskey("{}"))

        assertEquals(PasskeyLoginResult.LOGGED_IN, viewModel.loginWithPasskey().await())
        assertEquals(listOf("token"), storedTokens)
    }

    @Test
    fun `a session that cannot be started does not log in`() = runTest {
        canStartSession = false
        arePushNotificationsEnabled = true
        isPushRegistrationSuccessful = false
        val viewModel = createViewModel(SignInResult.WithPasskey("{}"))

        assertEquals(PasskeyLoginResult.FAILED, viewModel.loginWithPasskey().await())
        assertEquals(false, viewModel.login().await())
        assertEquals(false, viewModel.handleOidcCallback("code").await())
        assertEquals(emptyList(), scheduledRegistrations)
    }

    @Test
    fun `a failed passkey request does not log in`() = runTest {
        val viewModel = createViewModel(SignInResult.Failure(Exception("failed")))

        assertEquals(PasskeyLoginResult.FAILED, viewModel.loginWithPasskey().await())
        assertEquals(emptyList(), storedTokens)
    }

    @Test
    fun `a failed push registration keeps the login and is repeated in the background`() = runTest {
        arePushNotificationsEnabled = true
        isPushRegistrationSuccessful = false

        val logins: List<suspend (LoginViewModel) -> Any> = listOf(
            { it.login().await() },
            { it.handleOidcCallback("code").await() },
            { it.loginWithPasskey().await() }
        )
        val results = logins.map { login ->
            storedTokens.clear()
            login(createViewModel(SignInResult.WithPasskey("{}")))
        }

        assertEquals(listOf(true, true, PasskeyLoginResult.LOGGED_IN), results)
        assertEquals(List(3) { listOf("token") }, scheduledRegistrations)
    }

    @Test
    fun `a successful push registration is not repeated`() = runTest {
        arePushNotificationsEnabled = true

        assertEquals(true, createViewModel(SignInResult.NoCredential).login().await())
        assertEquals(listOf("token"), storedTokens)
        assertEquals(listOf("token"), registeredTokens)
        assertEquals(emptyList(), scheduledRegistrations)
    }

    @Test
    fun `a login without push notifications registers nothing`() = runTest {
        assertEquals(true, createViewModel(SignInResult.NoCredential).login().await())
        assertEquals(listOf("token"), storedTokens)
        assertEquals(emptyList(), registeredTokens)
        assertEquals(emptyList(), scheduledRegistrations)
    }

    private fun TestScope.createViewModel(signInResult: SignInResult): LoginViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        return LoginViewModel(
            savedStateHandle = SavedStateHandle(),
            accountService = object : AccountService {
                override val authenticationData: Flow<AccountService.AuthenticationData> = emptyFlow()

                override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean): Boolean {
                    storedTokens += jwt
                    return canStartSession
                }

                override suspend fun logout() = Unit
            },
            loginService = object : LoginService by DefaultLoginService() {
                override suspend fun loginWithCredentials(
                    username: String,
                    password: String,
                    rememberMe: Boolean,
                    serverUrl: String
                ) = NetworkResponse.Response(LoginResponse("token"))

                override suspend fun exchangeCodeForJwtToken(
                    code: String,
                    codeVerifier: String,
                    serverUrl: String
                ) = NetworkResponse.Response(LoginResponse("token"))
            },
            pushNotificationConfigurationService = PushConfigurationService(),
            pushNotificationJobService = object : PushNotificationJobService {
                override fun scheduleUploadPushNotificationDeviceConfigurationToServer() {
                    scheduledRegistrations += storedTokens.toList()
                }

                override suspend fun cancelPendingUploadPushNotificationDeviceConfigurationToServer() = Unit

                override suspend fun scheduleSignOutOnServer(
                    serverUrl: String,
                    loginName: String,
                    authToken: String,
                    firebaseToken: String?,
                    operationId: String
                ) = Unit

                override suspend fun cancelNotificationActionWork() = Unit
            },
            serverConfigurationService = object : ServerConfigurationService {
                override val serverUrl: Flow<String> = MutableStateFlow("https://artemis.example.org")
                override suspend fun updateServerUrl(serverUrl: String) = Unit
            },
            serverProfileInfoService = object : ServerProfileInfoService {
                override suspend fun getServerProfileInfo(serverUrl: String): NetworkResponse<ProfileInfo> =
                    NetworkResponse.Response(ProfileInfo())
            },
            networkStatusProvider = NetworkStatusProviderStub(),
            passkeyLoginService = object : PasskeyLoginService {
                override suspend fun getAuthenticationOptions() = NetworkResponse.Response("{}")

                override suspend fun loginWithPasskey(publicKeyCredentialJson: String) =
                    NetworkResponse.Response(LoginResponse("token"))
            },
            oidcAuthService = object : OidcAuthService {
                override val authCodeFlow: Flow<String> = emptyFlow()
                override fun launchOidcFlow(serverUrl: String, rememberMe: Boolean) = Unit
                override fun handleRedirectUri(uri: Uri?): Boolean = false
                override fun getAndClearCodeVerifier(): String? = "verifier"
            },
            androidCredentialService = object : AndroidCredentialService {
                override suspend fun createPasskey(
                    requestJson: String,
                    preferImmediatelyAvailableCredentials: Boolean
                ) = throw NotImplementedError()

                override suspend fun signIn(requestJson: String): SignInResult = signInResult
            }
        )
    }

    private inner class PushConfigurationService : PushNotificationConfigurationService {
        override val firebaseToken: Flow<String?> = flowOf(null)

        override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> =
            flowOf(arePushNotificationsEnabled)

        override fun getIsPushNotificationSetupSkippedFlow(serverUrl: String, username: String): Flow<Boolean> =
            flowOf(true)

        override suspend fun setPushNotificationSetupSkipped(serverUrl: String, username: String, isSkipped: Boolean) =
            Unit

        override suspend fun updateArePushNotificationEnabled(
            newIsEnabled: Boolean,
            serverUrl: String,
            authToken: String
        ): PushNotificationUpdateResult {
            registeredTokens += authToken
            return if (isPushRegistrationSuccessful) {
                PushNotificationUpdateResult.Successful
            } else {
                PushNotificationUpdateResult.Failed
            }
        }

        override suspend fun getCurrentAESKey(): SecretKey? = null

        override suspend fun storeAESKey(key: SecretKey) = Unit

        override suspend fun deleteAESKey() = Unit

        override suspend fun storeFirebaseToken(token: String?) = Unit
    }
}
