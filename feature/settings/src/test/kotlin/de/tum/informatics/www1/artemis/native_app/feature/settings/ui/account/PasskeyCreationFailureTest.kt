package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.account

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.feature.login.service.AndroidCredentialService
import de.tum.informatics.www1.artemis.native_app.feature.settings.service.PasskeySettingsService
import de.tum.informatics.www1.artemis.native_app.feature.settings.service.dto.PasskeyDTO
import de.tum.informatics.www1.artemis.native_app.feature.settings.service.dto.RegisterPasskeyResponseDTO
import de.tum.informatics.www1.artemis.native_app.feature.settings.ui.passkeys.PasskeysUseCase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PasskeyCreationFailureTest {

    @get:Rule
    val compose = createComposeRule()

    private val technicalMessage = "Client request(POST https://artemis.example) invalid: 500"
    private val exception = IOException(technicalMessage)

    private var options: NetworkResponse<String> = NetworkResponse.Response("{}")
    private var credential: AndroidCredentialService.PasskeyCreationResult =
        AndroidCredentialService.PasskeyCreationResult.Success("{}")

    @Test
    fun `a refused request for the options is explained without technical details`() {
        options = NetworkResponse.Failure(exception)

        createPasskey()

        assertFailureIsExplained()
    }

    @Test
    fun `a failure on the device is explained without technical details`() {
        credential = AndroidCredentialService.PasskeyCreationResult.Failure(exception)

        createPasskey()

        assertFailureIsExplained()
    }

    @Test
    fun `a refused registration is explained without technical details`() {
        createPasskey()

        assertFailureIsExplained()
    }

    private fun createPasskey() {
        val useCase = PasskeysUseCase(
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> = emptyFlow()
            },
            passkeySettingsService = service,
            androidCredentialService = credentialService,
            requestReload = emptyFlow(),
            coroutineScope = CoroutineScope(Dispatchers.Unconfined)
        )
        compose.setContent {
            MaterialTheme {
                AccountSettingsScreen(
                    accountDataState = DataState.Success(Account(username = "ada")),
                    passkeys = DataState.Success(emptyList()),
                    onDeleteProfilePicture = { CompletableDeferred() },
                    onUploadProfilePicture = { CompletableDeferred() },
                    onCreatePasskey = useCase::createPasskey,
                    onDeletePasskey = useCase::deletePasskey,
                    onLogout = {},
                    onRequestReload = {}
                )
            }
        }
        compose.onNodeWithText("Add new key").performScrollTo().performClick()
    }

    private fun assertFailureIsExplained() {
        compose.onNodeWithText("Passkey creation failed!").assertIsDisplayed()
        compose.onNodeWithText(technicalMessage, substring = true).assertDoesNotExist()
        compose.onNodeWithText("The passkey could not be created. Please try again.").assertIsDisplayed()
    }

    private val service = object : PasskeySettingsService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()

        override suspend fun getPasskeys(): NetworkResponse<List<PasskeyDTO>> = NetworkResponse.Response(emptyList())

        override suspend fun getRegistrationOptions(): NetworkResponse<String> = options

        override suspend fun registerPasskey(
            registerPasskeyJson: String
        ): NetworkResponse<RegisterPasskeyResponseDTO> = NetworkResponse.Failure(exception)

        override suspend fun deletePasskey(credentialId: String): NetworkResponse<Unit> =
            NetworkResponse.Failure(exception)
    }

    private val credentialService = object : AndroidCredentialService {
        override suspend fun createPasskey(
            requestJson: String,
            preferImmediatelyAvailableCredentials: Boolean
        ): AndroidCredentialService.PasskeyCreationResult = credential

        override suspend fun signIn(requestJson: String): AndroidCredentialService.SignInResult =
            AndroidCredentialService.SignInResult.NoCredential
    }
}
