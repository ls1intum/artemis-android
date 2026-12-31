package de.tum.informatics.www1.artemis.native_app.feature.login

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.login.login.PasswordTextField
import de.tum.informatics.www1.artemis.native_app.feature.login.register.RegisterViewModel
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.RegisterService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner

/**
 * What a screen reader announces for the buttons that only consist of an icon.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LoginControlDescriptionTest : BaseComposeTest() {

    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `the button in the password field says what it does`() {
        composeTestRule.setContent {
            PasswordTextField(
                modifier = Modifier,
                password = "password",
                label = "Password",
                updatePassword = {}
            )
        }

        composeTestRule.onNodeWithContentDescription("Show password").performClick()

        composeTestRule.onNodeWithContentDescription("Hide password").assertHasClickAction()
    }

    @Test
    fun `the buttons for the settings and for closing are named`() {
        val configuration = mockk<ServerConfigurationService> {
            every { serverUrl } returns flowOf("https://artemis.example.org")
        }
        val profileInfo = mockk<ServerProfileInfoService> {
            coEvery { getServerProfileInfo(any()) } returns
                    NetworkResponse.Response(ProfileInfo(registrationEnabled = true))
        }
        startKoin {
            modules(
                module {
                    single<ServerConfigurationService> { configuration }
                    single<ServerProfileInfoService> { profileInfo }
                    single<NetworkStatusProvider> { NetworkStatusProviderStub() }
                    single<RegisterService> { mockk() }
                    viewModelOf(::AccountViewModel)
                    viewModel { RegisterViewModel(SavedStateHandle(), get(), get(), get(), get()) }
                }
            )
        }
        composeTestRule.setContent {
            MaterialTheme {
                LoginUiScreen(
                    modifier = Modifier,
                    onLoggedIn = {},
                    onRequestOpenSettings = {},
                    onNavigatedToInstanceSelection = {}
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("Settings").assertHasClickAction()

        composeTestRule.onNodeWithText("Create account").performClick()

        composeTestRule.onNodeWithContentDescription("Close").assertHasClickAction()
    }
}
