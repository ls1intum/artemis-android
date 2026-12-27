package de.tum.informatics.www1.artemis.native_app.feature.login.login.login_options

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.feature.login.R
import de.tum.informatics.www1.artemis.native_app.feature.login.login.RememberLoginCheckBox


@Composable
internal fun OidcBasedLogin(
    modifier: Modifier,
    idpName: String?,
    rememberMe: Boolean,
    updateRememberMe: (Boolean) -> Unit,
    isLoginButtonEnabled: Boolean,
    termsCheckBox: @Composable () -> Unit,
    onLoginButtonClicked: () -> Unit
) {
    val elementModifier = Modifier.fillMaxWidth()
    Column(modifier = modifier) {
        RememberLoginCheckBox(
            modifier = elementModifier,
            rememberMe = rememberMe,
            updateRememberMe = updateRememberMe
        )

        termsCheckBox()

        val providerName = idpName?.takeIf { it.isNotBlank() }
            ?: stringResource(id = R.string.login_oidc_default_provider)
        Button(
            modifier = elementModifier,
            onClick = onLoginButtonClicked,
            enabled = isLoginButtonEnabled
        ) {
            Text(text = stringResource(id = R.string.login_oidc_button_label, providerName))
        }
    }
}
