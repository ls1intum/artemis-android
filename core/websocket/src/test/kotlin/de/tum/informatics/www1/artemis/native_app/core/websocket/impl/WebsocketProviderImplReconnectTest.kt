package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.AppForegroundProvider
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider.NetworkStatus
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.ByteString
import org.hildan.krossbow.websocket.WebSocketClient
import org.hildan.krossbow.websocket.WebSocketConnection
import org.hildan.krossbow.websocket.WebSocketConnectionException
import org.hildan.krossbow.websocket.WebSocketFrame
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Drives [WebsocketProviderImpl] against a fake websocket in virtual time. The backoff has no jitter here,
 * so the reconnect delays are exactly 1, 2, 4, 8, 16 and 30 seconds.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class WebsocketProviderImplReconnectTest {

    private object NoJitter : Random() {
        override fun nextBits(bitCount: Int): Int = 0
        override fun nextDouble(): Double = 0.5
    }

    private val serverUrl = MutableStateFlow("https://artemis.example.org")
    private val authenticationData = MutableStateFlow<AccountService.AuthenticationData>(
        AccountService.AuthenticationData.LoggedIn(authToken = "token", username = "user")
    )
    private val networkStatus = MutableSharedFlow<NetworkStatus>(replay = 1).apply {
        tryEmit(NetworkStatus.Internet)
    }
    private val foreground = MutableStateFlow(true)

    private val serverConfigurationService = object : ServerConfigurationService {
        override val serverUrl: Flow<String> = this@WebsocketProviderImplReconnectTest.serverUrl
        override suspend fun updateServerUrl(serverUrl: String) = Unit
    }

    private val accountService = object : AccountService {
        override val authenticationData: Flow<AccountService.AuthenticationData> =
            this@WebsocketProviderImplReconnectTest.authenticationData

        override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true
        override suspend fun logout() = Unit
    }

    private val networkStatusProvider = object : NetworkStatusProvider {
        override val currentNetworkStatus: Flow<NetworkStatus> = networkStatus
    }

    private val appForegroundProvider = object : AppForegroundProvider {
        override val isInForeground: Flow<Boolean> = foreground
    }

    /**
     * How a fake connection breaks: a socket failure (which, like OkHttp, fails the frames and calls the client's
     * error callback), a close frame of the server or a STOMP ERROR frame.
     */
    private enum class BreakMode { ERROR_CALLBACK, SERVER_CLOSE, STOMP_ERROR }

    /**
     * A websocket that answers the STOMP handshake. Every connection breaks after the next entry of
     * [sessionLifetimes] (the last entry repeats, null keeps the connection open) in the way of [breakMode].
     */
    private inner class FakeWebSocketClient(
        private val scope: TestScope,
        private val onError: () -> Unit
    ) : WebSocketClient {
        override val supportsCustomHeaders: Boolean = false

        val connectTimes = mutableListOf<Long>()
        val connections = mutableListOf<FakeConnection>()
        var failConnects = false
        var sessionLifetimes: List<Duration?> = listOf(null)
        var breakMode = BreakMode.ERROR_CALLBACK

        override suspend fun connect(
            url: String,
            protocols: List<String>,
            headers: Map<String, String>
        ): WebSocketConnection {
            connectTimes += scope.testScheduler.currentTime
            if (failConnects) {
                throw WebSocketConnectionException(url = url, cause = IllegalStateException("offline"))
            }
            val lifetime = sessionLifetimes[minOf(connectTimes.size, sessionLifetimes.size) - 1]
            return FakeConnection(url, lifetime).also { connections += it }
        }

        inner class FakeConnection(
            override val url: String,
            private val lifetime: Duration?
        ) : WebSocketConnection {
            private val frames = Channel<WebSocketFrame>(Channel.UNLIMITED)
            private var breakJob: Job? = null

            override val protocol: String? = null
            override val canSend: Boolean = true
            override val incomingFrames: Flow<WebSocketFrame> = frames.receiveAsFlow()

            override suspend fun sendText(frameText: String) {
                if (frameText.startsWith("CONNECT") || frameText.startsWith("STOMP")) {
                    frames.trySend(WebSocketFrame.Text("CONNECTED\nversion:1.2\nheart-beat:0,0\n\n\u0000"))
                    if (lifetime != null) {
                        breakJob = scope.backgroundScope.launch {
                            delay(lifetime)
                            when (breakMode) {
                                BreakMode.ERROR_CALLBACK -> fail()
                                BreakMode.SERVER_CLOSE -> {
                                    frames.trySend(WebSocketFrame.Close(1000, "bye"))
                                    frames.close()
                                }
                                BreakMode.STOMP_ERROR -> frames.trySend(
                                    WebSocketFrame.Text("ERROR\nmessage:boom\n\n\u0000")
                                )
                            }
                        }
                    }
                }
            }

            /**
             * A socket failure as OkHttp reports it, also when it arrives after the connection was closed.
             */
            fun fail() {
                frames.close(IOException("socket failure"))
                onError()
            }

            override suspend fun sendBinary(frameData: ByteString) = Unit

            override suspend fun close(code: Int, reason: String?) {
                breakJob?.cancel()
                frames.close()
            }
        }
    }

    private class Setup(val provider: WebsocketProviderImpl, val client: FakeWebSocketClient)

    private fun TestScope.setUp(): Setup {
        var client: FakeWebSocketClient? = null
        val provider = WebsocketProviderImpl(
            serverConfigurationService = serverConfigurationService,
            accountService = accountService,
            jsonProvider = JsonProvider(),
            networkStatusProvider = networkStatusProvider,
            appForegroundProvider = appForegroundProvider,
            coroutineContext = StandardTestDispatcher(testScheduler),
            reconnectBackoff = ReconnectBackoff(NoJitter),
            createWebSocketClient = { onError -> FakeWebSocketClient(this, onError).also { client = it } }
        )
        return Setup(provider, client!!)
    }

    private val connectionStates = mutableListOf<WebsocketProvider.WebsocketConnectionState>()

    private fun CoroutineScope.collect(provider: WebsocketProviderImpl): Job =
        launch { provider.connectionState.collect { connectionStates += it } }

    @Test
    fun `failed connects wait with an exponential backoff`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.failConnects = true
        backgroundScope.collect(provider)

        advanceTimeBy(31_001)

        assertEquals(listOf(0L, 1_000L, 3_000L, 7_000L, 15_000L, 31_000L), client.connectTimes)
    }

    @Test
    fun `sessions that break quickly escalate the backoff`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds)
        backgroundScope.collect(provider)

        advanceTimeBy(13_001)

        assertEquals(listOf(0L, 3_000L, 7_000L, 13_000L), client.connectTimes)
    }

    @Test
    fun `a stable session resets the backoff`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds, 2.seconds, 12.seconds, 2.seconds)
        backgroundScope.collect(provider)

        advanceTimeBy(20_001)

        // The third session lasts 12 s and breaks at 19 s; it reset the backoff, so the wait is 1 s again.
        assertEquals(listOf(0L, 3_000L, 7_000L, 20_000L), client.connectTimes)
    }

    @Test
    fun `requestTryReconnect connects at once and resets the backoff`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds)
        backgroundScope.collect(provider)

        // The third session breaks at 9 s, the next connect would be at 13 s.
        advanceTimeBy(10_000)
        provider.requestTryReconnect()
        advanceTimeBy(3_001)

        assertEquals(listOf(0L, 3_000L, 7_000L, 10_000L, 13_000L), client.connectTimes)
    }

    @Test
    fun `stopping the collection neither counts as a failure nor resets the backoff`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds)
        val first = backgroundScope.collect(provider)

        // The third session would break at 9 s; the collection stops before that, the sharing 1 s later.
        advanceTimeBy(7_500)
        first.cancel()
        advanceTimeBy(2_500)
        backgroundScope.collect(provider)
        advanceTimeBy(6_001)

        // A new collection connects at once, but the next failure still waits 4 s.
        assertEquals(listOf(0L, 3_000L, 7_000L, 10_000L, 16_000L), client.connectTimes)
    }

    @Test
    fun `a late failure of a replaced socket does not end the new session`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        backgroundScope.collect(provider)

        advanceTimeBy(5_000)
        provider.requestTryReconnect()
        advanceTimeBy(1_000)
        assertEquals(listOf(0L, 5_000L), client.connectTimes)

        client.connections.first().fail()
        advanceTimeBy(60_000)

        assertEquals(listOf(0L, 5_000L), client.connectTimes)
        assertEquals(WebsocketProvider.WebsocketConnectionState.WithSession(true), connectionStates.last())
    }

    @Test
    fun `a close frame of the server is a failure`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds)
        client.breakMode = BreakMode.SERVER_CLOSE
        backgroundScope.collect(provider)

        advanceTimeBy(7_001)

        assertEquals(listOf(0L, 3_000L, 7_000L), client.connectTimes)
    }

    @Test
    fun `a STOMP ERROR frame is a failure`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds)
        client.breakMode = BreakMode.STOMP_ERROR
        backgroundScope.collect(provider)

        advanceTimeBy(7_001)

        assertEquals(listOf(0L, 3_000L, 7_000L), client.connectTimes)
    }

    @Test
    fun `a session closed by the server reports disconnected and allows a network reconnect`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds, null)
        client.breakMode = BreakMode.SERVER_CLOSE
        backgroundScope.collect(provider)

        advanceTimeBy(2_500)
        assertEquals(WebsocketProvider.WebsocketConnectionState.WithSession(false), connectionStates.last())

        networkStatus.emit(NetworkStatus.Unavailable)
        networkStatus.emit(NetworkStatus.Internet)
        runCurrent()

        assertEquals(listOf(0L, 2_500L), client.connectTimes)
    }

    @Test
    fun `an account change of a connected session reports disconnected while the reconnect fails`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        backgroundScope.collect(provider)

        advanceTimeBy(5_000)
        assertEquals(WebsocketProvider.WebsocketConnectionState.WithSession(true), connectionStates.last())

        client.failConnects = true
        authenticationData.value = AccountService.AuthenticationData.LoggedIn(authToken = "other", username = "other")
        advanceTimeBy(1_001)

        assertEquals(listOf(0L, 5_000L, 6_000L), client.connectTimes)
        assertEquals(WebsocketProvider.WebsocketConnectionState.WithSession(false), connectionStates.last())
    }

    @Test
    fun `internet returning ends the wait, a repeated internet status does not`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.failConnects = true
        backgroundScope.collect(provider)

        advanceTimeBy(8_000)
        networkStatus.emit(NetworkStatus.Internet)
        advanceTimeBy(1_000)
        networkStatus.emit(NetworkStatus.Unavailable)
        advanceTimeBy(1_000)
        networkStatus.emit(NetworkStatus.Internet)
        advanceTimeBy(16_001)

        // The early attempt keeps the backoff level: the failures at 0, 1, 3 and 7 s used 1, 2, 4 and 8 s,
        // so the failure at 10 s waits 16 s.
        assertEquals(listOf(0L, 1_000L, 3_000L, 7_000L, 10_000L, 26_000L), client.connectTimes)
    }

    @Test
    fun `returning to the foreground ends the wait`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.failConnects = true
        backgroundScope.collect(provider)

        advanceTimeBy(8_000)
        foreground.value = false
        advanceTimeBy(1_000)
        foreground.value = true
        advanceTimeBy(16_001)

        assertEquals(listOf(0L, 1_000L, 3_000L, 7_000L, 9_000L, 25_000L), client.connectTimes)
    }

    @Test
    fun `network and foreground do not reconnect a connected session`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        backgroundScope.collect(provider)

        advanceTimeBy(5_000)
        networkStatus.emit(NetworkStatus.Unavailable)
        networkStatus.emit(NetworkStatus.Internet)
        foreground.value = false
        foreground.value = true
        runCurrent()
        advanceTimeBy(60_000)

        assertEquals(listOf(0L), client.connectTimes)
    }

    @Test
    fun `a server change connects at once and resets the backoff`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds)
        backgroundScope.collect(provider)

        advanceTimeBy(10_000)
        serverUrl.value = "https://other.example.org"
        advanceTimeBy(3_001)

        assertEquals(listOf(0L, 3_000L, 7_000L, 10_000L, 13_000L), client.connectTimes)
    }

    @Test
    fun `an account change connects at once and resets the backoff`() = runTest {
        val (provider, client) = setUp().let { it.provider to it.client }
        client.sessionLifetimes = listOf(2.seconds)
        backgroundScope.collect(provider)

        advanceTimeBy(10_000)
        authenticationData.value = AccountService.AuthenticationData.LoggedIn(authToken = "other", username = "other")
        advanceTimeBy(3_001)

        assertEquals(listOf(0L, 3_000L, 7_000L, 10_000L, 13_000L), client.connectTimes)
    }
}
