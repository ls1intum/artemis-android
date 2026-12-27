package de.tum.informatics.www1.artemis.native_app.feature.login.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.server_config.ProfileInfo
import de.tum.informatics.www1.artemis.native_app.core.ui.AwaitDeferredCompletion
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.common.ButtonWithLoadingAnimation
import de.tum.informatics.www1.artemis.native_app.feature.login.R
import de.tum.informatics.www1.artemis.native_app.feature.login.login.login_options.OidcBasedLogin
import de.tum.informatics.www1.artemis.native_app.feature.login.login.login_options.PasskeyBasedLogin
import de.tum.informatics.www1.artemis.native_app.feature.login.login.login_options.Saml2BasedLogin
import de.tum.informatics.www1.artemis.native_app.feature.login.service.LoginMethod
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import kotlinx.coroutines.Deferred

/*
 * Autofill code is taken and inspired by https://cs.android.com/androidx/platform/frameworks/support/+/androidx-main:compose/ui/ui/integration-tests/ui-demos/src/main/java/androidx/compose/ui/demos/autofill/ExplicitAutofillTypesDemo.kt
 * https://cs.android.com/androidx/platform/frameworks/support
 * */

@Composable
internal fun LoginScreen(
    modifier: Modifier,
    viewModel: LoginViewModel,
    onLoggedIn: () -> Unit,
    onClickSaml2Login: (rememberMe: Boolean) -> Unit
) {
    Box(modifier = modifier) {
        LoginUi(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            viewModel = viewModel,
            onLoggedIn = onLoggedIn,
            onClickSaml2Login = onClickSaml2Login
        )
    }
}

@Composable
internal fun LoginUi(
    modifier: Modifier,
    viewModel: LoginViewModel,
    onLoggedIn: () -> Unit,
    onClickSaml2Login: (rememberMe: Boolean) -> Unit
) {
    val linkOpener = LocalLinkOpener.current

    val username by viewModel.username.collectAsState()
    val password by viewModel.password.collectAsState()
    val rememberMe by viewModel.rememberMe.collectAsState()
    val authPhase by viewModel.authPhase.collectAsState()
    val loginOptions by viewModel.loginOptions.collectAsState()
    val singleSSOOption by viewModel.singleSSOOption.collectAsState()
    val hasUserAcceptedTerms by viewModel.hasUserAcceptedTerms.collectAsState()
    val isLoginButtonEnabled by viewModel.loginButtonEnabled.collectAsState()
    val isContinueButtonEnabled by viewModel.continueButtonEnabled.collectAsState()
    val serverUrl: String by viewModel.serverUrl.collectAsState()

    var displayLoginFailedDialog by rememberSaveable { mutableStateOf(false) }
    var displayNoPasskeyDialog by rememberSaveable { mutableStateOf(false) }

    val profileInfo = viewModel.serverProfileInfo.collectAsState().value
    val accountName = fromProfileInfo(profileInfo, "") { it.accountName.orEmpty() }
    val needsToAcceptTerms = fromProfileInfo(profileInfo, false) { it.needsToAcceptTerms }
    val isPasskeyLoginEnabled = fromProfileInfo(profileInfo, false) { it.isPasskeyLoginEnabled }

    var fetchOptionsJob: Deferred<Boolean>? by remember { mutableStateOf(null) }
    val loginJob by viewModel.loginJob.collectAsState()
    val loginWithPasskeyJob by viewModel.passkeyLoginJob.collectAsState()
    val oidcLoginJob by viewModel.oidcLoginJob.collectAsState()

    AwaitDeferredCompletion(job = fetchOptionsJob) { wasSuccessful ->
        fetchOptionsJob = null
        if (!wasSuccessful) {
            displayLoginFailedDialog = true
        }
    }

    AwaitDeferredCompletion(job = loginJob) { wasSuccessful ->
        viewModel.clearLoginJob()
        if (wasSuccessful) {
            onLoggedIn()
        } else {
            displayLoginFailedDialog = true
        }
    }

    AwaitDeferredCompletion(job = loginWithPasskeyJob) { result ->
        viewModel.clearPasskeyLoginJob()
        when (result) {
            PasskeyLoginResult.LOGGED_IN -> onLoggedIn()
            PasskeyLoginResult.NO_PASSKEY -> displayNoPasskeyDialog = true
            PasskeyLoginResult.CANCELLED -> {}
            PasskeyLoginResult.FAILED -> displayLoginFailedDialog = true
        }
    }

    AwaitDeferredCompletion(job = oidcLoginJob) { wasSuccessful ->
        viewModel.clearOidcLoginJob()
        if (wasSuccessful) {
            onLoggedIn()
        } else {
            displayLoginFailedDialog = true
        }
    }

    Column(
        modifier = modifier.then(Modifier.verticalScroll(rememberScrollState()))
    ) {
        if (authPhase == AuthPhase.USERNAME) {
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                text = stringResource(id = R.string.login_enter_username_to_continue, accountName),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
        }

        val formModifier = Modifier
            .padding(vertical = 16.dp)
            .widthIn(max = 600.dp)
            .fillMaxWidth(0.8f)
            .align(Alignment.CenterHorizontally)

        Column(
            modifier = formModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (singleSSOOption == null) {
                TextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = username,
                    onValueChange = viewModel::updateUsername,
                    enabled = authPhase == AuthPhase.USERNAME,
                    label = { Text(text = stringResource(id = R.string.login_username_label)) },
                    keyboardOptions = KeyboardOptions.Default.copy(
                        imeAction = if (authPhase == AuthPhase.USERNAME) ImeAction.Next else ImeAction.None
                    )
                )
            }

            if (authPhase == AuthPhase.USERNAME) {
                ButtonWithLoadingAnimation(
                    modifier = Modifier.fillMaxWidth(),
                    isLoading = fetchOptionsJob != null,
                    enabled = isContinueButtonEnabled && fetchOptionsJob == null,
                    onClick = { fetchOptionsJob = viewModel.fetchLoginOptions() }
                ) {
                    Text(text = stringResource(id = R.string.login_continue_button_text))
                }

                if (isPasskeyLoginEnabled) {
                    DividerWithText(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        text = { modifier ->
                            Text(
                                text = stringResource(id = R.string.login_password_or_saml_divider_text),
                                modifier = modifier,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    )
                    PasskeyBasedLogin(
                        modifier = Modifier.fillMaxWidth(),
                        onPasskeyLogin = { viewModel.loginWithPasskey() },
                        isLoggingIn = loginWithPasskeyJob != null,
                        isEnabled = fetchOptionsJob == null
                    )
                }
            }

            if (authPhase == AuthPhase.CREDENTIALS) {
                val termsCheckBox = @Composable {
                    if (needsToAcceptTerms) {
                        CheckboxWithText(
                            modifier = Modifier.fillMaxWidth(),
                            isChecked = hasUserAcceptedTerms,
                            text = stringResource(id = R.string.login_accept_terms_label),
                            onCheckedChanged = viewModel::updateUserAcceptedTerms
                        )
                    }
                }

                when (loginOptions?.loginMethod) {
                    LoginMethod.PASSWORD -> {
                        PasswordTextField(
                            modifier = Modifier.fillMaxWidth(),
                            password = password,
                            updatePassword = viewModel::updatePassword,
                            label = stringResource(id = R.string.login_password_label)
                        )

                        RememberLoginCheckBox(
                            modifier = Modifier.fillMaxWidth(),
                            rememberMe = rememberMe,
                            updateRememberMe = viewModel::updateRememberMe
                        )

                        termsCheckBox()

                        ButtonWithLoadingAnimation(
                            modifier = Modifier.fillMaxWidth(),
                            isLoading = loginJob != null,
                            onClick = { viewModel.login() },
                            enabled = isLoginButtonEnabled && loginJob == null
                        ) {
                            Text(text = stringResource(id = R.string.login_perform_login_button_text))
                        }

                        TextButton(
                            modifier = Modifier.align(Alignment.CenterHorizontally),
                            onClick = {
                                val link = URLBuilder(serverUrl)
                                    .appendPathSegments("account", "reset", "request")
                                    .buildString()
                                linkOpener.openLink(link)
                            }
                        ) {
                            Text(text = stringResource(id = R.string.login_password_forgot))
                        }
                    }

                    LoginMethod.SAML2 -> {
                        val saml2Config = (profileInfo as? DataState.Success)?.data?.saml2
                        if (saml2Config != null) {
                            Saml2BasedLogin(
                                modifier = Modifier.fillMaxWidth(),
                                saml2Config = saml2Config,
                                passwordLoginDisabled = true,
                                needsToAcceptTerms = needsToAcceptTerms,
                                hasUserAcceptedTerms = hasUserAcceptedTerms,
                                rememberMe = rememberMe,
                                updateRememberMe = viewModel::updateRememberMe,
                                termsCheckBox = termsCheckBox,
                                onLoginButtonClicked = { onClickSaml2Login(rememberMe) }
                            )
                        }
                    }

                    LoginMethod.OIDC -> {
                        OidcBasedLogin(
                            modifier = Modifier.fillMaxWidth(),
                            idpName = loginOptions?.idpName,
                            rememberMe = rememberMe,
                            updateRememberMe = viewModel::updateRememberMe,
                            isLoginButtonEnabled = profileInfo !is DataState.Loading &&
                                    (!needsToAcceptTerms || hasUserAcceptedTerms),
                            termsCheckBox = termsCheckBox,
                            onLoginButtonClicked = viewModel::loginWithOidc
                        )
                    }

                    null -> {}
                }

                if (singleSSOOption == null) {
                    TextButton(
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        onClick = viewModel::resetToUsernamePhase
                    ) {
                        Text(text = stringResource(id = R.string.login_back_button_text))
                    }
                }
                if (isPasskeyLoginEnabled) {
                    DividerWithText(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        text = { modifier ->
                            Text(
                                text = stringResource(id = R.string.login_password_or_saml_divider_text),
                                modifier = modifier,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    )
                    PasskeyBasedLogin(
                        modifier = Modifier.fillMaxWidth(),
                        onPasskeyLogin = { viewModel.loginWithPasskey() },
                        isLoggingIn = loginWithPasskeyJob != null,
                        isEnabled = fetchOptionsJob == null
                    )
                }
            }
        }
    }

    if (displayLoginFailedDialog) {
        AlertDialog(
            onDismissRequest = { displayLoginFailedDialog = false },
            title = { Text(text = stringResource(id = R.string.login_dialog_login_failed_title)) },
            text = { Text(text = stringResource(id = R.string.login_dialog_login_failed_message)) },
            confirmButton = {
                TextButton(onClick = { displayLoginFailedDialog = false }) {
                    Text(text = stringResource(id = R.string.login_dialog_login_failed_confirm))
                }
            }
        )
    }

    if (displayNoPasskeyDialog) {
        AlertDialog(
            onDismissRequest = { displayNoPasskeyDialog = false },
            title = { Text(text = stringResource(id = R.string.login_dialog_no_passkey_title)) },
            text = { Text(text = stringResource(id = R.string.login_dialog_no_passkey_message)) },
            confirmButton = {
                TextButton(onClick = { displayNoPasskeyDialog = false }) {
                    Text(text = stringResource(id = R.string.login_dialog_login_failed_confirm))
                }
            }
        )
    }
}

private fun <T> fromProfileInfo(
    dataState: DataState<ProfileInfo>,
    default: T,
    onSuccess: (ProfileInfo) -> T
): T = dataState.bind(onSuccess).orElse(default)
