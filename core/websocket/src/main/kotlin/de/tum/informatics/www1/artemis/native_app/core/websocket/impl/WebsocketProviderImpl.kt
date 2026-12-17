package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

import android.net.Uri
import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.AppForegroundProvider
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.device.internetRegained
import de.tum.informatics.www1.artemis.native_app.core.device.returnsToForeground
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.util.WebsocketCompressionUtil
import io.ktor.http.URLBuilder
import io.ktor.http.URLProtocol
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationStrategy
import org.hildan.krossbow.stomp.StompClient
import org.hildan.krossbow.stomp.StompReceipt
import org.hildan.krossbow.stomp.StompSession
import org.hildan.krossbow.stomp.config.HeartBeat
import org.hildan.krossbow.stomp.config.HeartBeatTolerance
import org.hildan.krossbow.stomp.conversions.kxserialization.StompSessionWithKxSerialization
import org.hildan.krossbow.stomp.conversions.kxserialization.json.withJsonConversions
import org.hildan.krossbow.stomp.headers.StompSendHeaders
import org.hildan.krossbow.stomp.subscribe
import org.hildan.krossbow.websocket.WebSocketClient
import org.hildan.krossbow.websocket.WebSocketConnection
import org.hildan.krossbow.websocket.WebSocketFrame
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(DelicateCoroutinesApi::class)
class WebsocketProviderImpl(
    serverConfigurationService: ServerConfigurationService,
    accountService: AccountService,
    private val jsonProvider: JsonProvider,
    private val networkStatusProvider: NetworkStatusProvider,
    appForegroundProvider: AppForegroundProvider,
    coroutineContext: CoroutineContext = EmptyCoroutineContext,
    allowReconnects: Boolean = true,
    private val reconnectBackoff: ReconnectBackoff = ReconnectBackoff(),
    createWebSocketClient: (onError: () -> Unit) -> WebSocketClient = { onError ->
        CustomOkHttpWebSocketClient(authTokenFlow = accountService.authToken, onError = onError)
    }
) : WebsocketProvider {

    companion object {
        private const val TAG = "WebsocketProvider"

        private val STABLE_SESSION_DURATION = 10.seconds
    }

    private class ConnectionLostException : Exception("The websocket connection was lost")

    private val onRequestReconnect = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val onWebsocketError = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val onReconnected = MutableSharedFlow<Unit>()

    private val webSocketClient =
        createWebSocketClient {
            Log.d(TAG, "Websocket on error. Emitting to try reconnect")
            val hasEmitted = onWebsocketError.tryEmit(Unit)
            Log.d(TAG, "Websocket closed. Emitted try reconnect=$hasEmitted")
        }

    /**
     * The deferred that the next opened connection completes when it ends.
     */
    @Volatile
    private var nextConnectionEnded: CompletableDeferred<Unit>? = null

    /**
     * Reports the end of every connection, whatever ends it: an error of the socket, a close frame of the server,
     * a STOMP ERROR frame or a frame that cannot be decoded. Each connection completes the deferred that was current
     * when it was opened, so a late end of an old connection never ends a newer session.
     */
    private val endObservingWebSocketClient = object : WebSocketClient by webSocketClient {
        override suspend fun connect(
            url: String,
            protocols: List<String>,
            headers: Map<String, String>
        ): WebSocketConnection {
            val connectionEnded = nextConnectionEnded
            val connection = webSocketClient.connect(url, protocols, headers)
            return if (connectionEnded == null) connection else EndObservingConnection(connection, connectionEnded)
        }
    }

    private class EndObservingConnection(
        private val delegate: WebSocketConnection,
        private val connectionEnded: CompletableDeferred<Unit>
    ) : WebSocketConnection by delegate {
        // A collector that stops early (e.g. the handshake waiting for the CONNECTED frame) cancels its collection;
        // only a completion or a failure of the frames means that the connection ended.
        override val incomingFrames: Flow<WebSocketFrame> =
            delegate.incomingFrames.onCompletion { cause ->
                if (cause !is CancellationException) connectionEnded.complete(Unit)
            }

        override suspend fun close(code: Int, reason: String?) {
            try {
                delegate.close(code, reason)
            } finally {
                connectionEnded.complete(Unit)
            }
        }
    }

    private val client =
        StompClient(endObservingWebSocketClient) {
            heartBeat = HeartBeat(60.seconds, 60.seconds)
            // Especially with the test servers, we often missed heartbeats and all websocket
            // subscriptions were closed. To prevent this, we increase the tolerance.
            heartBeatTolerance = HeartBeatTolerance(
                outgoingMargin = 5.seconds,
                incomingMargin = 5.seconds
            )
            gracefulDisconnect = false
            connectionTimeout = 20.minutes
            defaultSessionCoroutineContext = coroutineContext
        }

    /**
     * Whether a stomp session is currently established. Set to false as soon as a session ends for any reason.
     */
    private val isSessionConnected = MutableStateFlow(false)

    /**
     * The server and account of the last connection. Only a change of these resets the backoff; a restart for new
     * subscribers keeps it.
     */
    private var lastConnectionTarget: Triple<String, String, String>? = null

    /**
     * Internet returning or the app returning to the foreground ends a running backoff wait, but never restarts a
     * working session. It keeps the backoff level, so the next failure still waits.
     */
    private val reconnectWhileDisconnected: Flow<Unit> =
        merge(
            networkStatusProvider.internetRegained(),
            appForegroundProvider.returnsToForeground()
        )
            .filter { !isSessionConnected.value }

    /**
     * Connects a stomp session only if it is actually needed.
     * After 10 seconds of not having any subscribers, the session will be closes
     */
    private val session: Flow<StompSessionWithKxSerialization> =
        combine(
            serverConfigurationService.serverUrl,
            serverConfigurationService.host,
            accountService.authToken,
            merge(onRequestReconnect, reconnectWhileDisconnected)
                .filter { allowReconnects }
                .onStart { emit(Unit) }
        ) { serverUrl, host, authToken, _ -> Triple(serverUrl, host, authToken) }
            .transformLatest { target ->
                val (serverUrl, host, _) = target
                if (target != lastConnectionTarget) {
                    lastConnectionTarget = target
                    reconnectBackoff.reset()
                }

                emitAll(
                    channelFlow {
                        Log.d(TAG, "Websocket: Init")

                        // Listen before connecting, so an end right after the connect is not missed.
                        val connectionEnded = CompletableDeferred<Unit>()
                        launch(start = CoroutineStart.UNDISPATCHED) {
                            onWebsocketError.first()
                            connectionEnded.complete(Unit)
                        }
                        nextConnectionEnded = connectionEnded

                        val uri = Uri.parse(serverUrl)

                        val protocol = if (uri.scheme == "http") URLProtocol.WS else URLProtocol.WSS
                        val port = when {
                            uri.port == -1 && protocol == URLProtocol.WS -> 80
                            uri.port == -1 && protocol == URLProtocol.WSS -> 443
                            else -> uri.port
                        }

                        val url = URLBuilder(
                            protocol = protocol,
                            host = host,
                            port = port,
                            pathSegments = listOf("websocket", "websocket")
                        ).buildString()

                        val session = client
                            .connect(url = url)
                            .withJsonConversions(jsonProvider.applicationJsonConfiguration)

                        isSessionConnected.value = true
                        send(session)

                        onReconnected.emit(Unit)
                        Log.d(TAG, "Websocket: Connected")

                        // Only a session that stays connected for a while shows that the connection works again.
                        launch {
                            delay(STABLE_SESSION_DURATION)
                            reconnectBackoff.reset()
                        }

                        try {
                            connectionEnded.await()
                        } finally {
                            Log.d(TAG, "Websocket: Stopped")
                            isSessionConnected.value = false

                            //Graceful disconnect is disabled, runBlocking should not block
                            runBlocking {
                                withTimeoutOrNull(200.milliseconds) {
                                    session.disconnect()
                                }
                            }
                        }

                        if (!allowReconnects) awaitCancellation()
                        throw ConnectionLostException()
                    }
                        .retryWhen { e, attempt ->
                            // Never retry on cancellation
                            if (e !is CancellationException && allowReconnects) {
                                val backoffDelay = reconnectBackoff.nextDelay()
                                Log.d(TAG, "Websocket connection failure (attempt $attempt), retrying in $backoffDelay", e)
                                delay(backoffDelay)
                                true
                            } else false
                        }
                )
            }
            .shareIn(
                scope = GlobalScope + coroutineContext, // We share this is the app container
                started = SharingStarted.WhileSubscribed(
                    stopTimeout = 1.seconds, replayExpiration = Duration.ZERO
                ),
                replay = 1
            )

    override val connectionState: Flow<WebsocketProvider.WebsocketConnectionState> =
        session.transformLatest<StompSession, WebsocketProvider.WebsocketConnectionState> { _ ->
            emit(WebsocketProvider.WebsocketConnectionState.WithSession(true))

            // Wait until this session ends, whatever ends it
            isSessionConnected.first { !it }

            // After the end, we emit false, then wait for a new session.
            emit(WebsocketProvider.WebsocketConnectionState.WithSession(false))
        }
            .onStart { emit(WebsocketProvider.WebsocketConnectionState.Empty) }
            .shareIn(
                scope = GlobalScope + coroutineContext,
                started = SharingStarted.WhileSubscribed(),
                replay = 1
            )

    override val isConnected: Flow<Boolean> = connectionState
        .map { it.isConnected }
        .shareIn(
            scope = GlobalScope + coroutineContext,
            started = SharingStarted.WhileSubscribed(),
            replay = 1
        )

    override suspend fun <T> convertAndSend(
        headers: StompSendHeaders,
        body: T,
        serializer: SerializationStrategy<T>
    ): StompReceipt? = session.first().convertAndSend(headers, body, serializer)

    /**
     * Returns a flow that automatically unsubscribes once the collector is inactive.
     * The given flow can only be subscribed to once.
     */
    override fun <T : Any> subscribe(
        topic: String,
        deserializer: DeserializationStrategy<T>
    ): Flow<WebsocketProvider.WebsocketData<T>> {
        return session
            .transformLatest { currentSession ->
                val flow: Flow<WebsocketProvider.WebsocketData<T>> = flow {
                    emitAll(
                        currentSession.subscribe(topic)
                    )
                }
                    .onStart {
                        Log.d(TAG, "subscribe! $topic")
                        emit(WebsocketProvider.WebsocketData.Subscribe())
                    }
                    .onCompletion {
                        Log.d(TAG, "unsubscribe! $topic")
                    }
                    .catch { e ->
                        Log.e(TAG, "Subscription $topic reported error: ${e.localizedMessage}")
                    }
                    .map {
                        val deserialized = WebsocketCompressionUtil.deserializeMessage(
                            message = it,
                            jsonConfig = jsonProvider.applicationJsonConfiguration,
                            deserializer = deserializer
                        )
                        Log.d(TAG, "Received message: $deserialized")
                        return@map WebsocketProvider.WebsocketData.Message(deserialized)
                    }

                emitAll(
                    merge(
                        flow,
                        connectionState
                            .mapNotNull { currentState ->
                                if (currentState is WebsocketProvider.WebsocketConnectionState.WithSession && !currentState.isConnected) {
                                    WebsocketProvider.WebsocketData.Disconnect()
                                } else null
                            }
                    )
                        // Stop emitting on this flow if an error occurred and wait for a new session
                        .transformWhile { websocketData ->
                            emit(websocketData)

                            websocketData !is WebsocketProvider.WebsocketData.Disconnect
                        }
                )
            }
    }

    override fun <T : Any> subscribeMessage(
        topic: String,
        deserializer: DeserializationStrategy<T>
    ): Flow<T> {
        return subscribe(topic, deserializer).mapNotNull {
            when (it) {
                is WebsocketProvider.WebsocketData.Message -> it.message
                else -> null
            }
        }
    }

    override fun requestTryReconnect() {
        reconnectBackoff.reset()
        onRequestReconnect.tryEmit(Unit)
    }
}

