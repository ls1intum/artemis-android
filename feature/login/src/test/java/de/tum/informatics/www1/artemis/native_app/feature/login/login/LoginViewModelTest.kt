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
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.LoginService.LoginResponse
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.PasskeyLoginService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.oidc.OidcAuthService
import de.tum.informatics.www1.artemis.native_app.feature.login.test.DefaultLoginService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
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
        val viewModel = createViewModel(SignInResult.WithPasskey("{}"))

        assertEquals(PasskeyLoginResult.FAILED, viewModel.loginWithPasskey().await())
    }

    @Test
    fun `a failed passkey request does not log in`() = runTest {
        val viewModel = createViewModel(SignInResult.Failure(Exception("failed")))

        assertEquals(PasskeyLoginResult.FAILED, viewModel.loginWithPasskey().await())
        assertEquals(emptyList(), storedTokens)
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
            loginService = DefaultLoginService(),
            pushNotificationConfigurationService = PushDisabledService,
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
                override fun getAndClearCodeVerifier(): String? = null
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

    private object PushDisabledService : PushNotificationConfigurationService {
        override val firebaseToken: Flow<String?> = flowOf(null)

        override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> = flowOf(false)

        override fun getIsPushNotificationSetupSkippedFlow(serverUrl: String, username: String): Flow<Boolean> =
            flowOf(true)

        override suspend fun setPushNotificationSetupSkipped(serverUrl: String, username: String, isSkipped: Boolean) =
            Unit

        override suspend fun updateArePushNotificationEnabled(
            newIsEnabled: Boolean,
            serverUrl: String,
            authToken: String
        ): Boolean = throw NotImplementedError()

        override suspend fun getCurrentAESKey(): SecretKey? = null

        override suspend fun storeAESKey(key: SecretKey) = Unit

        override suspend fun deleteAESKey() = Unit

        override suspend fun storeFirebaseToken(token: String?) = Unit
    }
}
