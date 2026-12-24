package de.tum.informatics.www1.artemis.native_app.feature.login.saml2_login

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.google.accompanist.web.AccompanistWebViewClient
import com.google.accompanist.web.WebView
import com.google.accompanist.web.rememberWebViewNavigator
import com.google.accompanist.web.rememberWebViewState
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.feature.login.R
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.parseUrl

@Composable
internal fun Saml2LoginScreen(
    modifier: Modifier,
    viewModel: Saml2LoginViewModel,
    onLoggedIn: () -> Unit
) {
    val saml2LoginResponseDataState by viewModel.saml2LoginResponse.collectAsState()
    val serverUrl: String by viewModel.serverUrl.collectAsState()

    LaunchedEffect(saml2LoginResponseDataState) {
        val currentDataState = saml2LoginResponseDataState
        if (currentDataState is DataState.Success && currentDataState.data == Saml2LoginViewModel.Saml2LoginResponse.Success) {
            onLoggedIn()
        }
    }

    BasicDataStateUi(
        modifier = modifier,
        dataState = saml2LoginResponseDataState,
        loadingText = stringResource(id = R.string.login_saml_screen_login_response_loading),
        failureText = stringResource(id = R.string.login_saml_screen_login_response_failure),
        retryButtonText = stringResource(id = R.string.login_saml_screen_login_response_try_again),
        onClickRetry = viewModel::onRequestReload
    ) { loginResponse ->
        when (loginResponse) {
            Saml2LoginViewModel.Saml2LoginResponse.Success -> {
                // Simply display a loading bar. The user is navigated back by the LaunchedEffect
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            Saml2LoginViewModel.Saml2LoginResponse.SignInRequired -> {
                // Display webview for the user to login
                Saml2LoginWebView(
                    modifier = Modifier.fillMaxSize(),
                    serverUrl = serverUrl,
                    onSignInFinished = viewModel::onSignInFinished
                )
            }

            is Saml2LoginViewModel.Saml2LoginResponse.Error -> {
                when (loginResponse.statusCode) {
                    403 -> {
                        // Display forbidden error.
                        ErrorInfo(
                            modifier = Modifier.align(Alignment.Center),
                            errorText = if (loginResponse.errorHeader == INTERNAL_ACCOUNT_ERROR_KEY) {
                                stringResource(id = R.string.login_saml_screen_login_response_internal_account)
                            } else {
                                stringResource(
                                    id = R.string.login_saml_screen_login_response_forbidden,
                                    loginResponse.errorHeader
                                )
                            },
                            onRequestTryAgain = viewModel::onRequestReload
                        )
                    }

                    else -> {
                        ErrorInfo(
                            modifier = Modifier.align(Alignment.Center),
                            errorText = stringResource(
                                id = R.string.login_saml_screen_login_response_unexpected_error
                            ),
                            onRequestTryAgain = viewModel::onRequestReload
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorInfo(modifier: Modifier, errorText: String, onRequestTryAgain: () -> Unit) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = errorText,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )

        Button(onClick = onRequestTryAgain) {
            Text(text = stringResource(id = R.string.login_saml_screen_login_response_try_again))
        }
    }
}

/**
 * The server sends this translation key instead of a text if the account has a password of its own.
 */
private const val INTERNAL_ACCOUNT_ERROR_KEY = "home.errors.internalAccount"

/**
 * After a successful sign-in, the server redirects to its start page.
 */
internal fun isSaml2SignInFinished(pageUrl: String, serverUrl: String): Boolean {
    val page = parseUrl(pageUrl) ?: return false
    val server = parseUrl(serverUrl) ?: return false

    return page.protocol == server.protocol &&
            // The web view reports the host in lower case, the entered address may contain capital letters.
            page.host.equals(server.host, ignoreCase = true) &&
            page.port == server.port &&
            page.encodedPath.trimEnd('/') == server.encodedPath.trimEnd('/')
}

/**
 * Lets the user sign in at the identity provider.
 *
 * @param onSignInFinished called with the cookies of the session the user signed in with
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Saml2LoginWebView(
    modifier: Modifier,
    serverUrl: String,
    onSignInFinished: (sessionCookies: String) -> Unit
) {
    val url = remember(serverUrl) {
        URLBuilder(serverUrl)
            .appendPathSegments("saml2", "authenticate")
            .buildString()
    }

    val client = remember(serverUrl, onSignInFinished) {
        Saml2WebClient(serverUrl, onSignInFinished)
    }

    // A session left over from an earlier login would sign in the previous user, or no longer lead to the login page.
    // Saved, so that a recreated activity does not end the sign-in the user is in the middle of.
    var isPreviousSessionRemoved by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!isPreviousSessionRemoved) {
            CookieManager.getInstance().removeAllCookies { isPreviousSessionRemoved = true }
        }
    }

    val navigator = rememberWebViewNavigator()

    val state = rememberWebViewState(url = url)
    Box(modifier = modifier) {
        if (isPreviousSessionRemoved) {
            WebView(
                modifier = Modifier.fillMaxSize(),
                state = state,
                navigator = navigator,
                client = client,
                onCreated = {
                    it.settings.javaScriptEnabled = true
                    // Login pages of identity providers may depend on it
                    it.settings.domStorageEnabled = true
                }
            )
        }

        if (state.isLoading) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()

                Text(
                    text = stringResource(id = R.string.login_saml_screen_login_webview_loading),
                    style = MaterialTheme.typography.bodyLarge
                )

                Button(onClick = navigator::reload) {
                    Text(text = stringResource(id = R.string.login_saml_screen_login_webview_try_again))
                }
            }
        }
    }
}

private class Saml2WebClient(
    private val serverUrl: String,
    private val onSignInFinished: (sessionCookies: String) -> Unit
) : AccompanistWebViewClient() {

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)

        if (url != null && isSaml2SignInFinished(url, serverUrl)) {
            view.stopLoading()
            onSignInFinished(CookieManager.getInstance().getCookie(serverUrl).orEmpty())
        }
    }
}