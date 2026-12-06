package de.tum.informatics.www1.artemis.native_app.feature.login

import android.content.Context
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.common.test.DefaultTestTimeoutMillis
import de.tum.informatics.www1.artemis.native_app.core.common.test.EndToEndTest
import de.tum.informatics.www1.artemis.native_app.core.common.test.testServerUrl
import de.tum.informatics.www1.artemis.native_app.core.test.FakeAndroidKeyStoreRule
import de.tum.informatics.www1.artemis.native_app.core.test.coreTestModules
import de.tum.informatics.www1.artemis.native_app.core.test.initializeTestWorkManager
import de.tum.informatics.www1.artemis.native_app.core.test.test_setup.DefaultTimeoutMillis
import de.tum.informatics.www1.artemis.native_app.feature.login.login.LoginUi
import de.tum.informatics.www1.artemis.native_app.feature.login.login.LoginViewModel
import de.tum.informatics.www1.artemis.native_app.feature.login.test.adminPassword
import de.tum.informatics.www1.artemis.native_app.feature.login.test.adminUsername
import de.tum.informatics.www1.artemis.native_app.feature.login.test.user1Password
import de.tum.informatics.www1.artemis.native_app.feature.login.test.user1Username
import de.tum.informatics.www1.artemis.native_app.feature.push.PushCommunicationDatabaseProvider
import de.tum.informatics.www1.artemis.native_app.feature.push.pushModule
import io.mockk.mockk
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import org.koin.test.KoinTest
import org.koin.test.KoinTestRule
import org.koin.test.get
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import org.robolectric.util.Logger

@RunWith(RobolectricTestRunner::class)
@Category(EndToEndTest::class)
class LoginEndToEndTest : KoinTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val fakeAndroidKeyStoreRule = FakeAndroidKeyStoreRule()

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(InstrumentationRegistry.getInstrumentation().context)
        initializeTestWorkManager(InstrumentationRegistry.getInstrumentation().context)
        modules(coreTestModules)
        modules(loginModule, pushModule)
        modules(module {
            single<PushCommunicationDatabaseProvider> { mockk(relaxed = true) }
        })
    }

    @Before
    fun setup() {
        ShadowLog.stream = System.out
    }

    @Test(timeout = DefaultTestTimeoutMillis)
    fun `test login is successful`() {
        Logger.debug("Logging in with user $user1Username and $user1Password to server $testServerUrl")

        val viewModel = LoginViewModel(
            savedStateHandle = SavedStateHandle(),
            accountService = get(),
            loginService = get(),
            pushNotificationConfigurationService = get(),
            pushRegistrationCoordinator = get(),
            serverConfigurationService = get(),
            serverProfileInfoService = get(),
            networkStatusProvider = get(),
            passkeyLoginService = get(),
            oidcAuthService = get(),
            androidCredentialService = get(),
            coroutineContext = UnconfinedTestDispatcher()
        )

        var successfullyLoggedIn = false

        composeTestRule.setContent {
            LoginUi(
                modifier = Modifier.fillMaxSize(),
                viewModel = viewModel,
                onLoggedIn = {
                    successfullyLoggedIn = true
                },
                onClickSaml2Login = {}
            )
        }
        // enter username
        composeTestRule.onNodeWithText(
            context.getString(R.string.login_username_label)
        ).performTextInput(adminUsername)
        // go to 'credentials' phase
        composeTestRule.onNodeWithText("Continue")
            .performClick()

        composeTestRule.waitUntil(DefaultTimeoutMillis) {
            composeTestRule
                .onAllNodesWithText(context.getString(R.string.login_password_label))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        // enter the password
        composeTestRule.onNodeWithText(
            context.getString(R.string.login_password_label)
        ).performTextInput(adminPassword)
        // login to the account
        composeTestRule
            .onNodeWithText(context.getString(R.string.login_perform_login_button_text))
            .performClick()

        composeTestRule.waitUntil(DefaultTimeoutMillis) { successfullyLoggedIn }
    }
}