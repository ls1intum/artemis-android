package de.tum.informatics.www1.artemis.native_app.feature.login

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.toRoute
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.DefaultTransition
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import de.tum.informatics.www1.artemis.native_app.feature.login.service.ServerNotificationStorageService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.markPushNotificationSetupSkippedIfDisabled
import de.tum.informatics.www1.artemis.native_app.feature.push.ui.PushNotificationSettingsScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject


/**
 * @param isNotificationSetupPending true if the user is logged in, but has not finished the notification setup which
 * follows the login. Only the setup is shown then.
 */
@Serializable
data class LoginScreenRoute(
    val nextDestination: String?,
    val isNotificationSetupPending: Boolean = false
)

internal const val LOGIN_CONTINUATION_KEY = "login_continuation"

/**
 * @param nextDestination the deep link to a destination that should be opened after a successful login
 */
fun NavController.navigateToLogin(
    nextDestination: String? = null,
    builder: NavOptionsBuilder.() -> Unit
) {
    navigate(LoginScreenRoute(nextDestination), builder)
}

/**
 * Switch between actual login and notification configuration.
 */
fun NavGraphBuilder.loginNavGraph(
    onFinishedLoginFlow: (deepLink: String?) -> Unit,
    onRequestOpenSettings: () -> Unit
) {
    animatedComposable<LoginScreenRoute>(
        enterTransition = { DefaultTransition.fadeIn },
    ) {
        val screen = it.toRoute<LoginScreenRoute>()
        val nextDestinationValue = screen.nextDestination

        // Once changed, the next destination is kept in the saved state of this entry, so that it survives the
        // recreation of the activity. A stored null means that it was cleared.
        val savedStateHandle = it.savedStateHandle
        var nextDestination by remember {
            mutableStateOf(
                if (savedStateHandle.contains(LOGIN_CONTINUATION_KEY)) {
                    savedStateHandle.get<String>(LOGIN_CONTINUATION_KEY)
                } else if (nextDestinationValue == null || nextDestinationValue == "null") {
                    null
                } else {
                    nextDestinationValue
                }
            )
        }

        // A deep link opened while the login flow is shown replaces the next destination without restarting the login.
        val pendingDestination by PendingLoginDestination.destination.collectAsState()
        LaunchedEffect(pendingDestination) {
            val pending = pendingDestination ?: return@LaunchedEffect
            nextDestination = pending
            savedStateHandle[LOGIN_CONTINUATION_KEY] = pending
            PendingLoginDestination.destination.compareAndSet(pending, null)
        }

        val scope = rememberCoroutineScope()
        val serverNotificationStorageService: ServerNotificationStorageService = koinInject()
        val serverConfigurationService: ServerConfigurationService = koinInject()
        val pushNotificationConfigurationService: PushNotificationConfigurationService = koinInject()
        val accountService: AccountService = koinInject()

        var currentContent by rememberSaveable {
            mutableStateOf(
                if (screen.isNotificationSetupPending) {
                    LoginScreenContent.NOTIFICATION_SETTINGS
                } else {
                    LoginScreenContent.LOGIN
                }
            )
        }

        val onFinishedLoginFlowImpl = {
            // A deep link that arrived in the same moment has not been taken over yet.
            val latestPending = PendingLoginDestination.destination.getAndUpdate { null }
            onFinishedLoginFlow(latestPending ?: nextDestination)
        }

        AnimatedContent(
            targetState = currentContent,
            transitionSpec = {
                DefaultTransition.navigateForward
            },
            label = "Login <-> Notification configuration"
        ) { content ->
            when (content) {
                LoginScreenContent.LOGIN -> {
                    LoginUiScreen(
                        modifier = Modifier.fillMaxSize(),
                        onLoggedIn = {
                            // Only display notification settings on the first login for the server
                            scope.launch {
                                val serverUrl = serverConfigurationService.serverUrl.first()
                                if (serverNotificationStorageService.hasDisplayedForServer(serverUrl)) {
                                    onFinishedLoginFlowImpl()
                                } else {
                                    currentContent = LoginScreenContent.NOTIFICATION_SETTINGS
                                }
                            }
                        },
                        onRequestOpenSettings = onRequestOpenSettings,
                        onNavigatedToInstanceSelection = {
                            nextDestination = null
                            savedStateHandle[LOGIN_CONTINUATION_KEY] = null
                            PendingLoginDestination.destination.value = null
                        }
                    )
                }

                LoginScreenContent.NOTIFICATION_SETTINGS -> {
                    PushNotificationSettingsScreen(
                        modifier = Modifier.fillMaxSize(),
                        isInitialNotificationSettingsScreen = true,
                        onDone = {
                            scope.launch {
                                val serverUrl = serverConfigurationService.serverUrl.first()
                                serverNotificationStorageService.setHasDisplayed(serverUrl)
                                // Without a known user nothing is stored; such a user counts as skipped anyway.
                                val authenticationData = accountService.authenticationData.first()
                                if (authenticationData is AccountService.AuthenticationData.LoggedIn) {
                                    pushNotificationConfigurationService.markPushNotificationSetupSkippedIfDisabled(
                                        serverUrl = serverUrl,
                                        username = authenticationData.username
                                    )
                                }
                                onFinishedLoginFlowImpl()
                            }
                        }
                    )
                }
            }
        }
    }
}

private enum class LoginScreenContent {
    LOGIN,
    NOTIFICATION_SETTINGS
}