package de.tum.informatics.www1.artemis.native_app.feature.login.saml2_login

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider.NetworkStatus
import de.tum.informatics.www1.artemis.native_app.feature.login.saml2_login.Saml2LoginViewModel.Saml2LoginResponse
import de.tum.informatics.www1.artemis.native_app.feature.login.service.network.impl.LoginServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationJobService
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.crypto.SecretKey
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class Saml2LoginViewModelTest {

    private companion object {
        private const val SERVER_URL = "https://artemis.example.org"
        private const val SESSION = "JSESSIONID=signed-in"
    }

    private val serverUrl = MutableStateFlow(SERVER_URL)
    private val receivedCookies = mutableListOf<String?>()
    private val storedTokens = mutableListOf<String>()

    private var canStartSession = true
    private var serverWithPushNotifications: String? = null

    // The stored tokens at the time of each scheduled registration, which needs the session.
    private val scheduledRegistrations = mutableListOf<List<String>>()
    private var onStoreToken: suspend () -> Unit = {}
    private val networkStatus = MutableStateFlow<NetworkStatus>(NetworkStatus.Internet)

    private var statusAfterSignIn = HttpStatusCode.OK
    private var headersAfterSignIn = headersOf(HttpHeaders.SetCookie, "jwt=header.payload.signature; Path=/; HttpOnly")

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a user without a session is asked to sign in`() = runTest {
        val viewModel = createViewModel()

        assertEquals(Saml2LoginResponse.SignInRequired, viewModel.awaitResponse())
        assertEquals(listOf<String?>(null), receivedCookies)
    }

    @Test
    fun `a finished sign-in is exchanged for the token`() = runTest {
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)

        assertEquals(
            Saml2LoginResponse.Success,
            viewModel.awaitResponse { it != Saml2LoginResponse.SignInRequired }
        )
        assertEquals(listOf(null, SESSION), receivedCookies)
        assertEquals(listOf("header.payload.signature"), storedTokens)
    }

    @Test
    fun `a sign-in registers the device again if push notifications are enabled`() = runTest {
        serverWithPushNotifications = SERVER_URL
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)
        viewModel.awaitResponse { it == Saml2LoginResponse.Success }

        assertEquals(listOf(listOf("header.payload.signature")), scheduledRegistrations)
    }

    @Test
    fun `a sign-in registers nothing if push notifications are only enabled for another server`() = runTest {
        serverWithPushNotifications = "https://other.example.org"
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)
        viewModel.awaitResponse { it == Saml2LoginResponse.Success }

        assertEquals(emptyList(), scheduledRegistrations)
    }

    @Test
    fun `a lost connection does not interrupt the start of the session`() = runTest {
        val isStoring = CompletableDeferred<Unit>()
        val sessionStart = CompletableDeferred<Unit>()
        onStoreToken = {
            isStoring.complete(Unit)
            sessionStart.await()
        }
        val viewModel = createViewModel()
        viewModel.awaitResponse()
        viewModel.onSignInFinished(SESSION)
        isStoring.await()

        networkStatus.value = NetworkStatus.Unavailable
        runCurrent()
        sessionStart.complete(Unit)

        assertEquals(
            Saml2LoginResponse.Success,
            viewModel.awaitResponse { it != Saml2LoginResponse.SignInRequired }
        )
        assertEquals(listOf("header.payload.signature"), storedTokens)
        assertEquals(listOf(null, SESSION), receivedCookies)
    }

    @Test
    fun `a session that cannot be started is an error`() = runTest {
        canStartSession = false
        serverWithPushNotifications = SERVER_URL
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)

        assertEquals(
            Saml2LoginResponse.Error(200, ""),
            viewModel.awaitResponse { it != Saml2LoginResponse.SignInRequired }
        )
        assertEquals(emptyList(), scheduledRegistrations)
    }

    @Test
    fun `the reason of a refused user is kept and trying again starts a new sign-in`() = runTest {
        statusAfterSignIn = HttpStatusCode.Forbidden
        headersAfterSignIn = headersOf("X-artemisApp-error", "User was disabled.")
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)
        assertEquals(
            Saml2LoginResponse.Error(403, "User was disabled."),
            viewModel.awaitResponse { it != Saml2LoginResponse.SignInRequired }
        )

        viewModel.onRequestReload()
        assertEquals(
            Saml2LoginResponse.SignInRequired,
            viewModel.awaitResponse { it !is Saml2LoginResponse.Error }
        )
    }

    @Test
    fun `a session the server does not accept is an error and not another sign-in`() = runTest {
        statusAfterSignIn = HttpStatusCode.Unauthorized
        headersAfterSignIn = Headers.Empty
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)

        assertEquals(
            Saml2LoginResponse.Error(401, ""),
            viewModel.awaitResponse { it != Saml2LoginResponse.SignInRequired }
        )
    }

    @Test
    fun `a success without a token is an error`() = runTest {
        headersAfterSignIn = Headers.Empty
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)

        assertEquals(
            Saml2LoginResponse.Error(200, ""),
            viewModel.awaitResponse { it != Saml2LoginResponse.SignInRequired }
        )
    }

    @Test
    fun `a server error is retried and then reported as a failure`() = runTest {
        statusAfterSignIn = HttpStatusCode.ServiceUnavailable
        val viewModel = createViewModel()
        viewModel.awaitResponse()

        viewModel.onSignInFinished(SESSION)
        viewModel.saml2LoginResponse.first { it is DataState.Failure }

        assertEquals(listOf(null, SESSION, SESSION, SESSION), receivedCookies)
    }

    @Test
    fun `the session is not sent to another server`() = runTest {
        statusAfterSignIn = HttpStatusCode.Forbidden
        val viewModel = createViewModel()
        viewModel.awaitResponse()
        viewModel.onSignInFinished(SESSION)
        viewModel.awaitResponse { it is Saml2LoginResponse.Error }

        serverUrl.value = "https://other.example.org"
        viewModel.awaitResponse { it == Saml2LoginResponse.SignInRequired }

        assertEquals(listOf(null, SESSION, null), receivedCookies)
    }

    @Test
    fun `only the start page of the server finishes the sign-in`() {
        assertTrue(isSaml2SignInFinished("$SERVER_URL/", SERVER_URL))
        assertTrue(isSaml2SignInFinished(SERVER_URL, "$SERVER_URL/"))

        assertFalse(isSaml2SignInFinished("$SERVER_URL/saml2/authenticate", SERVER_URL))
        assertFalse(isSaml2SignInFinished("$SERVER_URL/login/saml2/sso/idp", SERVER_URL))
        assertFalse(isSaml2SignInFinished("https://idp.example.org/", SERVER_URL))
        assertFalse(isSaml2SignInFinished("https://artemis.example.org.evil.example/", SERVER_URL))
        assertFalse(isSaml2SignInFinished("http://artemis.example.org/", SERVER_URL))
        assertFalse(isSaml2SignInFinished("about:blank", SERVER_URL))
    }

    @Test
    fun `capital letters in the address of the server do not matter`() {
        // The web view reports the host in lower case.
        assertTrue(isSaml2SignInFinished("$SERVER_URL/", "https://Artemis.Example.org"))
    }

    private suspend fun Saml2LoginViewModel.awaitResponse(
        predicate: (Saml2LoginResponse) -> Boolean = { true }
    ): Saml2LoginResponse {
        val dataState = saml2LoginResponse.first {
            it is DataState.Failure || (it is DataState.Success && predicate(it.data))
        }
        return (dataState as? DataState.Success)?.data ?: error("The request failed: $dataState")
    }

    private fun TestScope.createViewModel(): Saml2LoginViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))

        val engine = MockEngine { request ->
            val cookies = request.headers[HttpHeaders.Cookie]
            receivedCookies += cookies
            if (cookies == SESSION) {
                respond("", statusAfterSignIn, headersAfterSignIn)
            } else {
                respond("", HttpStatusCode.Unauthorized)
            }
        }

        return Saml2LoginViewModel(
            rememberMe = true,
            serverConfigurationService = object : ServerConfigurationService {
                override val serverUrl: Flow<String> = this@Saml2LoginViewModelTest.serverUrl
                override suspend fun updateServerUrl(serverUrl: String) = Unit
            },
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus: Flow<NetworkStatus> = networkStatus
            },
            loginService = LoginServiceImpl(
                object : KtorProvider {
                    // Set up like KtorProviderImpl
                    override val ktorClient = HttpClient(engine) {
                        expectSuccess = true
                        install(ContentNegotiation) {
                            json()
                        }
                    }
                }
            ),
            accountService = RecordingAccountService(),
            pushNotificationConfigurationService = PushConfigurationService(),
            pushNotificationJobService = RecordingPushJobService()
        )
    }

    private inner class RecordingAccountService : AccountService {
        override val authenticationData: Flow<AccountService.AuthenticationData>
            get() = throw NotImplementedError()

        override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean): Boolean {
            storedTokens += jwt
            onStoreToken()
            return canStartSession
        }

        override suspend fun logout() = throw NotImplementedError()
    }

    private inner class RecordingPushJobService : PushNotificationJobService {
        override fun scheduleUploadPushNotificationDeviceConfigurationToServer() {
            scheduledRegistrations += storedTokens.toList()
        }

        override suspend fun cancelPendingUploadPushNotificationDeviceConfigurationToServer() =
            throw NotImplementedError()

        override suspend fun scheduleSignOutOnServer(
            serverUrl: String,
            loginName: String,
            authToken: String,
            firebaseToken: String?,
            operationId: String
        ) = throw NotImplementedError()

        override suspend fun cancelNotificationActionWork() = throw NotImplementedError()
    }

    private inner class PushConfigurationService : PushNotificationConfigurationService {
        override val firebaseToken: Flow<String?>
            get() = throw NotImplementedError()

        override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> =
            flowOf(serverUrl == serverWithPushNotifications)

        override fun getIsPushNotificationSetupSkippedFlow(serverUrl: String, username: String) =
            throw NotImplementedError()

        override suspend fun setPushNotificationSetupSkipped(serverUrl: String, username: String, isSkipped: Boolean) =
            throw NotImplementedError()

        override suspend fun updateArePushNotificationEnabled(
            newIsEnabled: Boolean,
            serverUrl: String,
            authToken: String
        ) = throw NotImplementedError()

        override suspend fun getCurrentAESKey(): SecretKey = throw NotImplementedError()

        override suspend fun storeAESKey(key: SecretKey) = throw NotImplementedError()

        override suspend fun deleteAESKey() = throw NotImplementedError()

        override suspend fun storeFirebaseToken(token: String?) = throw NotImplementedError()
    }
}
