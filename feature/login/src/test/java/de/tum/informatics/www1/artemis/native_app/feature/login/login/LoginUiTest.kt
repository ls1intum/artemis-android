package de.tum.informatics.www1.artemis.native_app.feature.login.login

import android.os.Looper
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.OidcConfig
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.Saml2Config
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.login.service.AndroidCredentialService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.LoginMethod
import de.tum.informatics.www1.artemis.native_app.feature.login.service.LoginOptionsDto
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.LoginService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.PasskeyLoginService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.oidc.OidcAuthService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.IOException
import java.time.Duration
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LoginUiTest {

    @get:Rule
    val compose = createComposeRule()

    // Null if the server info cannot be loaded.
    private val profileInfo = CompletableDeferred<ProfileInfo?>()
    private var loginMethod = LoginMethod.PASSWORD
    private val serverAnswer = CompletableDeferred<Unit>()
    private var logins = 0

    @Test
    fun `a login that ends after the screen was recreated is completed`() {
        profileInfo.complete(ProfileInfo())
        val viewModel = createViewModel()
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Content(viewModel) }
        openCredentials(viewModel)
        compose.onNodeWithText("Sign in").performScrollTo().performClick()

        restorationTester.emulateSavedInstanceStateRestore()
        serverAnswer.complete(Unit)
        compose.waitForIdle()

        assertEquals(1, logins)
    }

    @Test
    fun `a passkey login that ends after the screen was recreated is completed`() {
        profileInfo.complete(ProfileInfo(activeModuleFeatures = listOf("passkey")))
        val viewModel = createViewModel()
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Content(viewModel) }
        compose.onNodeWithText("Sign in with Passkey").performScrollTo().performClick()

        restorationTester.emulateSavedInstanceStateRestore()
        serverAnswer.complete(Unit)
        compose.waitForIdle()

        assertEquals(1, logins)
    }

    @Test
    fun `the passkey login appears once the server is known to support it`() {
        setContent(createViewModel())
        compose.onNodeWithText("Sign in with Passkey").assertDoesNotExist()

        profileInfo.complete(ProfileInfo(activeModuleFeatures = listOf("passkey")))

        compose.onNodeWithText("Sign in with Passkey").assertExists()
    }

    @Test
    fun `the terms have to be accepted for the password login`() {
        assertTermsAreRequired(LoginMethod.PASSWORD, buttonText = "Sign in")
    }

    @Test
    fun `the terms have to be accepted for the saml2 login`() {
        assertTermsAreRequired(LoginMethod.SAML2, buttonText = "IdP Login")
    }

    @Test
    fun `the terms have to be accepted for the oidc login`() {
        assertTermsAreRequired(LoginMethod.OIDC, buttonText = "Sign in with IdP")
    }

    @Test
    fun `the password login waits until the server has told whether terms have to be accepted`() {
        val viewModel = createViewModel()
        setContent(viewModel)
        openCredentials(viewModel)
        compose.onNodeWithText("Sign in").assertIsNotEnabled()

        profileInfo.complete(ProfileInfo())

        compose.onNodeWithText("Sign in").assertIsEnabled()
    }

    @Test
    fun `the oidc login waits until the server has told whether terms have to be accepted`() {
        loginMethod = LoginMethod.OIDC
        val viewModel = createViewModel()
        setContent(viewModel)
        openCredentials(viewModel)
        compose.onNodeWithText("Sign in with IdP").assertIsNotEnabled()

        profileInfo.complete(ProfileInfo())

        compose.onNodeWithText("Sign in with IdP").assertIsEnabled()
    }

    @Test
    fun `a failure to load the server info does not block the password login`() {
        assertLoginIsPossibleWithoutProfileInfo(LoginMethod.PASSWORD, buttonText = "Sign in")
    }

    @Test
    fun `a failure to load the server info does not block the oidc login`() {
        assertLoginIsPossibleWithoutProfileInfo(LoginMethod.OIDC, buttonText = "Sign in with IdP")
    }

    @Test
    fun `the terms are not shown if the server does not ask for them`() {
        profileInfo.complete(ProfileInfo())
        val viewModel = createViewModel()
        setContent(viewModel)

        openCredentials(viewModel)

        compose.onNodeWithText("Accept terms").assertDoesNotExist()
        compose.onNodeWithText("Sign in").assertIsEnabled()
    }

    private fun assertLoginIsPossibleWithoutProfileInfo(method: LoginMethod, buttonText: String) {
        loginMethod = method
        profileInfo.complete(null)
        val viewModel = createViewModel()
        setContent(viewModel)

        openCredentials(viewModel)
        // The server info only counts as failed after some attempts with a pause in between.
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))

        compose.onNodeWithText(buttonText).assertIsEnabled()
    }

    private fun assertTermsAreRequired(method: LoginMethod, buttonText: String) {
        loginMethod = method
        profileInfo.complete(
            ProfileInfo(
                needsToAcceptTerms = true,
                saml2 = Saml2Config(buttonLabel = "IdP Login"),
                oidc = OidcConfig()
            )
        )
        val viewModel = createViewModel()
        setContent(viewModel)
        openCredentials(viewModel)
        val loginButton = compose.onNode(hasText(buttonText) and hasClickAction())
        loginButton.assertIsNotEnabled()

        compose.onNodeWithText("Accept terms").performScrollTo().assertIsDisplayed()
        // The automatic login is the first check box.
        compose.onAllNodes(isToggleable())[1].performScrollTo().performClick()

        loginButton.assertIsEnabled()
        assertEquals(true, viewModel.rememberMe.value)
    }

    private fun setContent(viewModel: LoginViewModel) {
        compose.setContent { Content(viewModel) }
    }

    @Composable
    private fun Content(viewModel: LoginViewModel) {
        MaterialTheme {
            LoginUi(
                modifier = Modifier,
                viewModel = viewModel,
                onLoggedIn = { logins++ },
                onClickSaml2Login = {}
            )
        }
    }

    private fun openCredentials(viewModel: LoginViewModel) {
        viewModel.updateUsername("ada")
        viewModel.updatePassword("password")
        compose.onNodeWithText("Continue").performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun createViewModel(): LoginViewModel {
        val accountService = mockk<AccountService>()
        coEvery { accountService.storeAccessToken(any(), any()) } returns true

        val loginService = mockk<LoginService>()
        coEvery { loginService.fetchLoginOptions(any(), any()) } answers {
            NetworkResponse.Response(LoginOptionsDto(loginMethod, "IdP"))
        }
        coEvery { loginService.loginWithCredentials(any(), any(), any(), any()) } coAnswers {
            serverAnswer.await()
            NetworkResponse.Response(LoginService.LoginResponse("token"))
        }

        val passkeyLoginService = mockk<PasskeyLoginService>()
        coEvery { passkeyLoginService.getAuthenticationOptions() } returns NetworkResponse.Response("{}")
        coEvery { passkeyLoginService.loginWithPasskey(any()) } coAnswers {
            serverAnswer.await()
            NetworkResponse.Response(LoginService.LoginResponse("token"))
        }

        val androidCredentialService = mockk<AndroidCredentialService>()
        coEvery { androidCredentialService.signIn(any()) } returns
                AndroidCredentialService.SignInResult.WithPasskey("{}")

        val pushNotificationConfigurationService = mockk<PushNotificationConfigurationService>()
        every { pushNotificationConfigurationService.getArePushNotificationsEnabledFlow(any()) } returns flowOf(false)

        val serverConfigurationService = mockk<ServerConfigurationService>()
        every { serverConfigurationService.serverUrl } returns MutableStateFlow("https://artemis.example.org")

        val serverProfileInfoService = mockk<ServerProfileInfoService>()
        coEvery { serverProfileInfoService.getServerProfileInfo(any()) } coAnswers {
            profileInfo.await()
                ?.let { NetworkResponse.Response(it) }
                ?: NetworkResponse.Failure(IOException("offline"))
        }

        val oidcAuthService = mockk<OidcAuthService>()
        every { oidcAuthService.authCodeFlow } returns emptyFlow()

        return LoginViewModel(
            savedStateHandle = SavedStateHandle(),
            accountService = accountService,
            loginService = loginService,
            pushNotificationConfigurationService = pushNotificationConfigurationService,
            pushNotificationJobService = mockk(),
            serverConfigurationService = serverConfigurationService,
            serverProfileInfoService = serverProfileInfoService,
            networkStatusProvider = NetworkStatusProviderStub(),
            passkeyLoginService = passkeyLoginService,
            oidcAuthService = oidcAuthService,
            androidCredentialService = androidCredentialService
        )
    }
}
