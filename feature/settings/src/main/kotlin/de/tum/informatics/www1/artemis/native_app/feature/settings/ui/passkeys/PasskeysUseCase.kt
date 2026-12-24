package de.tum.informatics.www1.artemis.native_app.feature.settings.ui.passkeys

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.performAutoReloadingNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.feature.login.service.AndroidCredentialService
import de.tum.informatics.www1.artemis.native_app.feature.settings.service.PasskeySettingsService
import de.tum.informatics.www1.artemis.native_app.feature.settings.service.dto.PasskeyDTO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow

private const val TAG = "PasskeysUseCase"

class PasskeysUseCase(
    networkStatusProvider: NetworkStatusProvider,
    private val passkeySettingsService: PasskeySettingsService,
    private val androidCredentialService: AndroidCredentialService,
    requestReload: Flow<Unit>,
    private val coroutineScope: CoroutineScope,
) {

    val passkeys: StateFlow<DataState<List<PasskeyDTO>>> = passkeySettingsService.performAutoReloadingNetworkCall(
        networkStatusProvider = networkStatusProvider,
        manualReloadFlow = requestReload
    ) {
        getPasskeys()
    }
        .stateIn(coroutineScope, SharingStarted.Lazily)

    sealed class CreationResult {
        data object Success : CreationResult()
        data object Cancelled : CreationResult()
        data object Failure : CreationResult()
    }

    fun createPasskey(): Deferred<CreationResult> {
        return coroutineScope.async {
            val options = passkeySettingsService.getRegistrationOptions()
            if (options is NetworkResponse.Failure) {
                Log.e(TAG, "Failed to load the passkey registration options", options.exception)
                return@async CreationResult.Failure
            }

            val requestJson = (options as NetworkResponse.Response).data
            val result = androidCredentialService.createPasskey(requestJson)

            if (result is AndroidCredentialService.PasskeyCreationResult.Failure) {
                Log.e(TAG, "Failed to create passkey", result.error)
                return@async CreationResult.Failure
            }

            if (result is AndroidCredentialService.PasskeyCreationResult.Cancelled) {
                return@async CreationResult.Cancelled
            }

            val publicKeyCredentialResponseJson =
                (result as AndroidCredentialService.PasskeyCreationResult.Success).registrationResponseJson

            val registrationServerResponse = passkeySettingsService.registerPasskey(
                publicKeyCredentialResponseJson,
            )

            when (registrationServerResponse) {
                is NetworkResponse.Failure -> {
                    Log.e(TAG, "Failed to register passkey", registrationServerResponse.exception)
                    CreationResult.Failure
                }
                is NetworkResponse.Response -> {
                    val success = registrationServerResponse.data.success
                    if (!success) {
                        Log.e(TAG, "Failed to register passkey: Registration call result was not successful")
                        return@async CreationResult.Failure
                    }

                    Log.d(TAG, "Successfully registered passkey")
                    CreationResult.Success
                }
            }
        }
    }

    fun deletePasskey(credentialId: String): Deferred<CreationResult> {
        return coroutineScope.async {
            val response = passkeySettingsService.deletePasskey(credentialId)
            if (response is NetworkResponse.Failure) {
                Log.e(TAG, "Failed to delete passkey: ${response.exception}")
                return@async CreationResult.Failure
            }
            Log.d(TAG, "Successfully deleted passkey with credential ID: $credentialId")
            CreationResult.Success
        }
    }
}