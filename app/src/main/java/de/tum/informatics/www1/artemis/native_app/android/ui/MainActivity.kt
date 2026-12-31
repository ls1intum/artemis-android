package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.google.android.gms.oss.licenses.OssLicensesMenuActivity
import de.tum.informatics.www1.artemis.native_app.android.BuildConfig
import de.tum.informatics.www1.artemis.native_app.android.R
import de.tum.informatics.www1.artemis.native_app.android.ui.share_picker.navigateToSharePicker
import de.tum.informatics.www1.artemis.native_app.android.ui.theme.AppTheme
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProvider
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProviderImpl
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.withPrevious
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.isLoggedIn
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalWindowSizeClassProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.WindowSizeClassProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.alert.TextAlertDialog
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.IncomingLinkNormalizer
import de.tum.informatics.www1.artemis.native_app.core.ui.markdown.link_resolving.LocalMarkdownLinkResolver
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.navigateToCourseIris
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.DashboardScreenRoute
import de.tum.informatics.www1.artemis.native_app.feature.force_update.repository.UpdateRepository
import de.tum.informatics.www1.artemis.native_app.feature.force_update.ui.navigateToUpdateScreen
import de.tum.informatics.www1.artemis.native_app.feature.iris.ask.IrisNavigation
import de.tum.informatics.www1.artemis.native_app.feature.iris.ask.LocalIrisNavigation
import de.tum.informatics.www1.artemis.native_app.feature.iris.chat.navigateToIrisChat
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.login.LoginScreenRoute
import de.tum.informatics.www1.artemis.native_app.feature.login.PendingLoginDestination
import de.tum.informatics.www1.artemis.native_app.feature.login.navigateToLogin
import de.tum.informatics.www1.artemis.native_app.feature.login.service.ServerNotificationStorageService
import de.tum.informatics.www1.artemis.native_app.feature.login.service.oidc.OidcAuthService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.LocalVisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContextManager
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleMetisContextReporter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisiblePostList
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleStandalonePostDetails
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationTap
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.koin.android.ext.android.get
import org.koin.compose.koinInject

private const val IN_APP_SCHEME = "artemis"

/**
 * When the user is logged in, immediately display the course overview. If the app was closed before the user finished
 * the notification setup after the login, it is shown again, like on iOS. The [link] is opened afterwards.
 */
internal fun startDestinationOf(isLoggedIn: Boolean, isNotificationSetupPending: Boolean, link: Uri?): Any = when {
    !isLoggedIn -> LoginScreenRoute(null)
    isNotificationSetupPending -> LoginScreenRoute(
        nextDestination = link?.toString(),
        isNotificationSetupPending = true
    )
    else -> DashboardScreenRoute
}

/**
 * Main and only activity used in the android app.
 * Navigation is handled by decompose and jetpack compose.
 */
class MainActivity : AppCompatActivity(),
    VisibleMetisContextReporter {

    private val serverConfigurationService: ServerConfigurationService = get()
    private val accountService: AccountService = get()
    private val oidcAuthService: OidcAuthService = get()
    private val communicationNotificationManager: CommunicationNotificationManager = get()
    private val sessionGate: SessionGate = get()
    private val serverNotificationStorageService: ServerNotificationStorageService = get()
    private val pendingConversationShares: PendingConversationShares = get()
    private val shareToConversationIntake = ShareToConversationIntake(sessionGate, get(), pendingConversationShares)

    override val visibleMetisContexts: MutableStateFlow<List<VisibleMetisContext>> =
        MutableStateFlow(
            emptyList()
        )

    /**
     * A deep link received while the activity is running, e.g. from tapping a notification.
     * The id distinguishes two requests for the same link.
     */
    private data class PendingDeepLink(val id: Long, val uri: Uri)

    private data class WrongServerRequest(val currentHost: String, val link: Uri)

    private val pendingDeepLink = MutableStateFlow<PendingDeepLink?>(null)
    private var nextPendingDeepLinkId = 0L

    private var wrongServerRequest by mutableStateOf<WrongServerRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // A share from another app is replaced before anything reads the intent, see ShareToConversationIntake.
        intent?.let { received ->
            intent = shareToConversationIntake.sanitise(this, received, isRecreated = savedInstanceState != null)
        }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Must happen before anything reads the intent, the navigation also handles the deep link of the intent itself.
        IncomingLinkNormalizer.normalizeIntent(intent)

        val appVersionProvider = get<AppVersionProvider>() as AppVersionProviderImpl
        appVersionProvider.appVersion = AppVersion(
            versionCode = BuildConfig.VERSION_CODE,
            fullVersionName = BuildConfig.VERSION_NAME
        )

        val visibleMetisContextManager = object :
            VisibleMetisContextManager {
            override fun registerMetisContext(metisContext: VisibleMetisContext) {
                visibleMetisContexts.value += metisContext

                cancelCommunicationNotifications(metisContext)
            }

            override fun unregisterMetisContext(metisContext: VisibleMetisContext) {
                visibleMetisContexts.value -= metisContext
            }

            override fun getRegisteredMetisContexts(): List<VisibleMetisContext> {
                return visibleMetisContexts.value
            }
        }

        // Waiting for the login state also waits until the session was restored.
        val (currentHost, isLoggedIn) = runBlocking {
            serverConfigurationService.serverUrl.first()
                .toUri().host to (accountService.authenticationData.first() is AccountService.AuthenticationData.LoggedIn)
        }

        // A recreated activity already handled the tap of its notification. The session must be
        // restored by now, otherwise the tap would be taken for one of an ended session.
        if (savedInstanceState == null) {
            handleNotificationTap(intent)
        }

        val data = intent?.data
        if (oidcAuthService.handleRedirectUri(data)) {
            intent?.data = null
        }
        // When the activity is recreated, the navigation restores its state and the link of the intent was already
        // handled. Handling it again would replay dialogs and replace an active login.
        val isInitialStart = savedInstanceState == null
        val newHost = if (isInitialStart && data != null && data.scheme == "https") data.host else null

        val hasServerMismatch = newHost != null && newHost != currentHost
        val requiresLogin = hasServerMismatch || !isLoggedIn

        if (hasServerMismatch && data != null) {
            wrongServerRequest = WrongServerRequest(currentHost = currentHost.orEmpty(), link = data)
        }

        val isNotificationSetupPending = isLoggedIn && runBlocking {
            !serverNotificationStorageService.hasDisplayedForServer(serverConfigurationService.serverUrl.first())
        }

        val startDestination = startDestinationOf(
            isLoggedIn = isLoggedIn,
            isNotificationSetupPending = isNotificationSetupPending,
            link = intent?.data?.takeIf { isInitialStart && !hasServerMismatch }
        )

        if (hasServerMismatch || requiresLogin || isNotificationSetupPending) {
            intent.data = null
        }

        setContent {
            AppTheme {
                CompositionLocalProvider(
                    LocalVisibleMetisContextManager provides visibleMetisContextManager,
                ) {
                    val navController = rememberNavController()

                    val navigateToDeepLinkLogin = {
                        navController.navigateToLogin(nextDestination = data.toString()) {
                            popUpTo(navController.graph.id) {
                                inclusive = true
                            }
                        }
                    }

                    LaunchedEffect(hasServerMismatch, requiresLogin) {
                        if (!hasServerMismatch && requiresLogin) {
                            if (isInitialStart) {
                                navigateToDeepLinkLogin()
                            } else {
                                // The restored screens require a login again, e.g. after the process was killed while
                                // not staying logged in. An active login flow is kept, including its next destination.
                                navController.currentBackStackEntryFlow.first()
                                if (navController.currentDestination?.hasRoute<LoginScreenRoute>() != true) {
                                    navController.navigateToLogin {
                                        popUpTo(navController.graph.id) {
                                            inclusive = true
                                        }
                                    }
                                }
                            }
                        }
                    }

                    MainActivityComposeUi(startDestination, navController)

                    LaunchedEffect(navController) {
                        // Deep links can only be handled once the navigation graph is set.
                        navController.currentBackStackEntryFlow.first()

                        // The navigation handles the link that started the app and ignores it if it matches no destination.
                        val initialLink = intent?.data
                        if (isInitialStart && initialLink != null && !navController.graph.hasDeepLink(initialLink)) {
                            showLinkCannotBeOpened(this@MainActivity)
                        }

                        pendingDeepLink.filterNotNull().collect { request ->
                            handleDeepLinkWhileRunning(request.uri, navController)
                            // A newer request that arrived in the meantime is kept.
                            pendingDeepLink.compareAndSet(request, null)
                        }
                    }

                    wrongServerRequest?.let { request ->
                        TextAlertDialog(
                            title = stringResource(id = R.string.deep_link_wrong_host_dialog_title),
                            text = stringResource(
                                id = R.string.deep_link_wrong_host_dialog_message,
                                request.currentHost,
                                request.link.host.orEmpty()
                            ),
                            confirmButtonText = stringResource(id = R.string.deep_link_wrong_host_dialog_positive),
                            dismissButtonText = stringResource(id = R.string.deep_link_wrong_host_dialog_negative),
                            onPressPositiveButton = {
                                lifecycleScope.launch {
                                    // Changing the server ends the session of the current server.
                                    val newUrl = request.link.scheme + "://" + request.link.host.orEmpty()
                                    serverConfigurationService.updateServerUrl(newUrl)

                                    navController.navigateToLogin(nextDestination = request.link.toString()) {
                                        popUpTo(navController.graph.id) {
                                            inclusive = true
                                        }
                                    }

                                    if (wrongServerRequest == request) wrongServerRequest = null
                                }
                            },
                            onDismissRequest = {
                                if (wrongServerRequest == request) wrongServerRequest = null
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        // A share from another app is replaced before anything reads the intent, see ShareToConversationIntake.
        val sanitised = shareToConversationIntake.sanitise(this, intent, isRecreated = false)
        super.onNewIntent(sanitised)
        setIntent(sanitised)
        handleNotificationTap(sanitised)
        if (oidcAuthService.handleRedirectUri(sanitised.data)) {
            sanitised.data = null
            return
        }

        // MainActivity is singleTask, so a deep link that arrives while it is running, e.g. from a notification,
        // ends up here and is not handled by the navigation on its own.
        IncomingLinkNormalizer.normalizeIntent(sanitised)
        val uri = sanitised.data ?: return
        nextPendingDeepLinkId += 1
        pendingDeepLink.value = PendingDeepLink(id = nextPendingDeepLinkId, uri = uri)
    }

    /**
     * Handles a deep link received while the activity is running, in the same order as on a cold start:
     * links to another server ask to switch the server, an active login flow continues with the link afterwards,
     * a logged in user is navigated directly and a logged out user is asked to log in first.
     */
    private suspend fun handleDeepLinkWhileRunning(uri: Uri, navController: NavHostController) {
        val currentHost = serverConfigurationService.serverUrl.first().toUri().host.orEmpty()
        when (uri.scheme) {
            IN_APP_SCHEME -> Unit
            "https" -> if (uri.host != currentHost) {
                wrongServerRequest = WrongServerRequest(currentHost = currentHost, link = uri)
                return
            }

            else -> return
        }

        // A newer supported link replaces a still open question about switching the server.
        wrongServerRequest = null

        val isLoginShown = navController.currentDestination?.hasRoute<LoginScreenRoute>() == true
        val isLoggedIn = accountService.authenticationData.first() is AccountService.AuthenticationData.LoggedIn

        when {
            isLoginShown -> PendingLoginDestination.destination.value = uri.toString()
            // The picker of a share keeps a single copy of itself, see navigateToSharePicker.
            isLoggedIn -> {
                val token = sessionGate.currentSnapshot()?.token
                val isWaiting = { requestId: String ->
                    token != null && pendingConversationShares.isWaiting(requestId, token)
                }
                if (!navController.navigateToSharePicker(uri, isWaiting)) {
                    try {
                        navController.navigate(uri)
                    } catch (_: IllegalArgumentException) {
                        // The link does not match any destination of the app.
                        showLinkCannotBeOpened(this)
                    }
                }
            }

            else -> navController.navigateToLogin(nextDestination = uri.toString()) {
                popUpTo(navController.graph.id) {
                    inclusive = true
                }
            }
        }
    }

    @Composable
    private fun MainActivityComposeUi(startDestination: Any, navController: NavHostController) {
        // Listen for when the user get logged out (e.g. because their token has expired)
        // This only happens when the user has the app running for multiple days or the user logged out manually
        LaunchedEffect(Unit) {
            accountService.authenticationData.withPrevious()
                .map { (prev, now) -> prev?.isLoggedIn to now.isLoggedIn }
                .collect { (wasLoggedIn, isLoggedIn) ->
                    if (wasLoggedIn == true && !isLoggedIn) {
                        navController.navigateToLogin {
                            popUpTo(DashboardScreenRoute) {
                                inclusive = true
                            }
                        }
                    }
                }
        }

        val windowSizeClassProvider = remember {
            object : WindowSizeClassProvider {
                @Composable
                override fun provideWindowSizeClass(): WindowSizeClass =
                    calculateWindowSizeClass(
                        activity = this@MainActivity
                    )
            }
        }

        val linkOpener = remember {
            AppLinkOpener(this@MainActivity, navController)
        }

        val irisNavigation = remember {
            object : IrisNavigation {
                override fun openIrisTab(courseId: Long) = navController.navigateToCourseIris(courseId)

                override fun openChat(courseId: Long, sessionId: Long, context: IrisContext) =
                    navController.navigateToIrisChat(courseId, sessionId, context = context)
            }
        }

        CompositionLocalProvider(
            LocalWindowSizeClassProvider provides windowSizeClassProvider,
            LocalLinkOpener provides linkOpener,
            LocalIrisNavigation provides irisNavigation,
            LocalArtemisImageProvider provides koinInject(),
            LocalMarkdownLinkResolver provides koinInject(),
            LocalArtemisContextProvider provides koinInject()
        ) {
            val lifecycleOwner = LocalLifecycleOwner.current
            val updateRepository = koinInject<UpdateRepository>()
            val updateResult by updateRepository.updateResultFlow.collectAsState()
            val serverUrl by serverConfigurationService.serverUrl.collectAsState(initial = "")

            LaunchedEffect(serverUrl, lifecycleOwner) {
                lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        updateRepository.triggerUpdateCheck()
                        delay(60.seconds)
                    }
                }
            }

            LaunchedEffect(updateResult?.minVersion) {
                if (updateResult?.updateAvailable == true) {
                    navController.navigateToUpdateScreen(
                        updateResult!!.currentVersion,
                        updateResult!!.minVersion,
                        updateResult!!.recommendedVersion
                    )
                }
            }

            NavHost(navController = navController, startDestination = startDestination) {
                rootNavGraph(
                    navController = navController,
                    onDisplayThirdPartyLicenses = {
                        val intent =
                            Intent(this@MainActivity, OssLicensesMenuActivity::class.java)
                        startActivity(intent)
                    },
                    onOpenPlayStore = ::openPlayStore,
                    onSkipUpdate = {
                        // Mark this recommended update as dismissed
                        updateRepository.dismissRecommendedUpdate()
                        navController.navigateUp()
                    }
                )
            }
        }
    }


    /**
     * A notification of an ended session only opens the app, without navigating to its target.
     */
    private fun handleNotificationTap(intent: Intent) {
        CommunicationNotificationTap.handle(this, intent, sessionGate, communicationNotificationManager)
    }

    override fun onResume() {
        super.onResume()

        visibleMetisContexts.value.forEach(::cancelCommunicationNotifications)
    }

    private fun cancelCommunicationNotifications(visibleMetisContext: VisibleMetisContext) {
        when (visibleMetisContext) {
            is VisibleStandalonePostDetails -> lifecycleScope.launch {
                commitForCurrentSession {
                    communicationNotificationManager.deleteCommunication(
                        PushCommunicationKey(PushCommunicationKind.THREAD, visibleMetisContext.postId)
                    )
                }
            }

            // The conversation is open, so all of its notifications are cleared, including those of its threads.
            is VisiblePostList -> lifecycleScope.launch {
                commitForCurrentSession {
                    communicationNotificationManager.deleteConversationCommunications(
                        courseId = visibleMetisContext.metisContext.courseId,
                        conversationId = visibleMetisContext.metisContext.conversationId
                    )
                }
            }

            else -> Unit
        }
    }

    /**
     * The stored notifications belong to the session, they are only changed while it is current.
     */
    private suspend fun commitForCurrentSession(block: suspend () -> Unit) {
        val token = sessionGate.currentSnapshot()?.token ?: return
        sessionGate.commitIfCurrent(token, block = block)
    }

    private fun openPlayStore() {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${packageName}"))
            startActivity(intent)
        } catch (e: Exception) {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=${packageName}")
            )
            startActivity(webIntent)
        }
    }
}

