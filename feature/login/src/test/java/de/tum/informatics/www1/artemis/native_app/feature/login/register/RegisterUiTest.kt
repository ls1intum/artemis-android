package de.tum.informatics.www1.artemis.native_app.feature.login.register

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.SavedStateHandle
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerProfileInfoService
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.RegisterService
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Locale
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class RegisterUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val defaultLocale = Locale.getDefault()
    private val serverAnswer = CompletableDeferred<Unit>()
    private var status = HttpStatusCode.Created
    private val registeredUsers = mutableListOf<User>()
    private var finishedRegistrations = 0
    private val viewModel = createViewModel()

    @After
    fun tearDown() {
        Locale.setDefault(defaultLocale)
    }

    @Test
    fun `the errors name the allowed number of characters`() {
        setContent()

        viewModel.updateUsername("ada")
        viewModel.updatePassword("short")
        viewModel.updateConfirmPassword("short")
        compose.onNodeWithText("Your username is required to be at least 4 characters.").assertExists()
        compose.onNodeWithText("Your password is required to be at least 8 characters.").assertExists()
        compose.onNodeWithText("Your confirmation password is required to be at least 8 characters.").assertExists()

        viewModel.updateUsername("a".repeat(51))
        viewModel.updatePassword("a".repeat(51))
        viewModel.updateConfirmPassword("a".repeat(51))
        compose.onNodeWithText("Your username cannot be longer than 50 characters.").assertExists()
        compose.onNodeWithText("Your password cannot be longer than 50 characters.").assertExists()
        compose.onNodeWithText("Your confirmation password cannot be longer than 50 characters.").assertExists()
    }

    @Test
    fun `a successful registration points to the confirmation email`() {
        serverAnswer.complete(Unit)
        setContent()

        register()

        compose.onNodeWithText("Please check your email for confirmation.").assertIsDisplayed()
        assertEquals(0, finishedRegistrations)
        compose.onNodeWithText("OK", ignoreCase = true).performClick()
        compose.waitForIdle()
        assertEquals(1, finishedRegistrations)
    }

    @Test
    fun `a registration that ends after the screen was recreated is reported`() {
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Content() }
        register()

        restorationTester.emulateSavedInstanceStateRestore()
        serverAnswer.complete(Unit)

        compose.onNodeWithText("Please check your email for confirmation.").assertIsDisplayed()
    }

    @Test
    fun `a failed registration is still explained after the screen was recreated`() {
        status = HttpStatusCode.BadRequest
        serverAnswer.complete(Unit)
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Content() }
        register()

        restorationTester.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("Something went wrong while registering you. Please try again.").assertIsDisplayed()
    }

    @Test
    fun `different passwords are still explained after the screen was recreated`() {
        val restorationTester = StateRestorationTester(compose)
        restorationTester.setContent { Content() }
        register(confirmPassword = "passwort")

        restorationTester.emulateSavedInstanceStateRestore()

        compose.onNodeWithText("The password and its confirmation do not match!").assertIsDisplayed()
    }

    @Test
    fun `the language is sent without script and region`() {
        Locale.setDefault(Locale.forLanguageTag("sr-Latn-RS"))
        serverAnswer.complete(Unit)
        setContent()

        register()

        assertEquals(listOf("sr"), registeredUsers.map { it.langKey })
    }

    private fun register(confirmPassword: String = "password") {
        viewModel.updateFirstName("Ada")
        viewModel.updateLastName("Lovelace")
        viewModel.updateUsername("lovelace")
        viewModel.updateEmail("ada@example.org")
        viewModel.updatePassword("password")
        viewModel.updateConfirmPassword(confirmPassword)
        compose.onNode(hasText("Register") and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
    }

    private fun setContent() {
        compose.setContent { Content() }
    }

    @Composable
    private fun Content() {
        MaterialTheme {
            RegisterUi(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                viewModel = viewModel,
                onRegistered = { finishedRegistrations++ }
            )
        }
    }

    private fun createViewModel() = RegisterViewModel(
        savedStateHandle = SavedStateHandle(),
        registerService = object : RegisterService {
            override suspend fun register(account: User, serverUrl: String): NetworkResponse<HttpStatusCode> {
                registeredUsers += account
                serverAnswer.await()
                return NetworkResponse.Response(status)
            }
        },
        serverConfigurationService = object : ServerConfigurationService {
            override val serverUrl: Flow<String> = MutableStateFlow("https://artemis.example.org")
            override suspend fun updateServerUrl(serverUrl: String) = Unit
        },
        serverProfileInfoService = object : ServerProfileInfoService {
            override suspend fun getServerProfileInfo(serverUrl: String): NetworkResponse<ProfileInfo> =
                NetworkResponse.Response(ProfileInfo(registrationEnabled = true))
        },
        networkStatusProvider = NetworkStatusProviderStub()
    )
}
