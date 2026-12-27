package de.tum.informatics.www1.artemis.native_app.feature.login.login

import android.content.Context
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import de.tum.informatics.www1.artemis.native_app.feature.login.R
import de.tum.informatics.www1.artemis.native_app.feature.login.login.login_options.OidcBasedLogin
import io.mockk.every
import io.mockk.mockk
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The login has the same texts as in the iOS app. */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LoginTextsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the login names its fields as on iOS`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        assertEquals("Username", context.getString(R.string.login_username_label))
        assertEquals("Remember me", context.getString(R.string.login_remember_me_label))
        assertEquals("Select university", context.getString(R.string.account_change_artemis_instance_label))
        assertEquals(
            "Enter your TUM username to continue",
            context.getString(R.string.login_enter_username_to_continue, "TUM")
        )
    }

    @Test
    fun `the button names the provider`() {
        showOidcLogin(idpName = "TUM Login")

        compose.onNodeWithText("Sign in with TUM Login").assertExists()
    }

    @Test
    fun `the button of a provider without a name does not mention another protocol`() {
        showOidcLogin(idpName = null)

        compose.onNodeWithText("Sign in with SSO").assertExists()
    }

    @Test
    fun `the username is only asked for until it is entered`() {
        val authPhase = MutableStateFlow(AuthPhase.USERNAME)
        val viewModel = loginViewModel(authPhase)
        compose.setContent {
            LoginUi(
                modifier = Modifier,
                viewModel = viewModel,
                onLoggedIn = {},
                onClickSaml2Login = {}
            )
        }
        compose.onNodeWithText("Enter your TUM username to continue").assertExists()

        authPhase.value = AuthPhase.CREDENTIALS

        compose.onNodeWithText("Enter your TUM username to continue").assertDoesNotExist()
    }

    private fun loginViewModel(phase: StateFlow<AuthPhase>) = mockk<LoginViewModel>(relaxed = true) {
        every { username } returns MutableStateFlow("student")
        every { password } returns MutableStateFlow("")
        every { rememberMe } returns MutableStateFlow(true)
        every { authPhase } returns phase
        every { loginOptions } returns MutableStateFlow(null)
        every { singleSSOOption } returns MutableStateFlow(null)
        every { loginButtonEnabled } returns MutableStateFlow(false)
        every { continueButtonEnabled } returns MutableStateFlow(true)
        every { serverUrl } returns MutableStateFlow("https://artemis.example.org")
        every { serverProfileInfo } returns MutableStateFlow(DataState.Success(ProfileInfo(accountName = "TUM")))
        every { oidcLoginJob } returns MutableStateFlow(null)
        every { loginJob } returns MutableStateFlow(null)
        every { passkeyLoginJob } returns MutableStateFlow(null)
    }

    private fun showOidcLogin(idpName: String?) {
        compose.setContent {
            OidcBasedLogin(
                modifier = Modifier,
                idpName = idpName,
                rememberMe = false,
                updateRememberMe = {},
                isLoginButtonEnabled = true,
                termsCheckBox = {},
                onLoginButtonClicked = {}
            )
        }
    }
}
