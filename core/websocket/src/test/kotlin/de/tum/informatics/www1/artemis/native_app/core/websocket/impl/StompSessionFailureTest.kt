package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.ByteString
import org.hildan.krossbow.stomp.headers.StompSubscribeHeaders
import org.hildan.krossbow.websocket.WebSocketClient
import org.hildan.krossbow.websocket.WebSocketConnection
import org.hildan.krossbow.websocket.WebSocketException
import org.hildan.krossbow.websocket.WebSocketFrame
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.EOFException
import kotlin.coroutines.CoroutineContext
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * What happens to a STOMP session of the app when its web socket fails.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class StompSessionFailureTest {

    /**
     * When the web socket fails, the session hands the failure to every subscription, while the app leaves its
     * subscriptions at the same time, because it waits for a new session. A subscription that is left while it is
     * handing on the failure has no one to take it, and the failure ends up as an unhandled exception.
     * `runTest` fails the test with every exception that no coroutine handled, as Android crashes the app on it.
     */
    @Test
    fun `a subscription that is left while the web socket fails does not end in an unhandled exception`() = runTest {
        leaveSubscriptionWhileSessionFails(WebSocketException("web socket error", EOFException()))
    }

    @Test
    fun `a failure that is not one of the connection still ends in an unhandled exception`() {
        assertFailsWith<IllegalStateException> {
            runTest {
                leaveSubscriptionWhileSessionFails(IllegalStateException("A bug"))
            }
        }
    }

    private suspend fun TestScope.leaveSubscriptionWhileSessionFails(failure: Throwable) {
        val webSocketClient = FakeWebSocketClient()
        val sessionDispatcher = HookedDispatcher(StandardTestDispatcher(testScheduler))
        val sessionJob = Job()
        val session = WebsocketProviderImpl.createStompClient(webSocketClient).connect(
            url = "ws://localhost/websocket/websocket",
            sessionCoroutineContext = sessionJob + sessionDispatcher
        )

        val subscription = session.subscribe(StompSubscribeHeaders(destination = "/topic/test"))
        val subscriber = backgroundScope.launch(Dispatchers.Unconfined) {
            subscription.collect {}
        }

        // The coroutine of the session that feeds this subscription is the channel the subscription reads from.
        // On the device the app leaves the subscription on another thread, so that it sometimes happens while this
        // coroutine hands on the failure. Leaving it exactly then makes that timing the same in every run.
        sessionDispatcher.watchedJob = sessionJob.children.single { it is ReceiveChannel<*> }
        sessionDispatcher.onDispatchWhileWatchedJobRuns = { subscriber.cancel() }

        webSocketClient.incomingFrames.close(failure)
        runCurrent()

        assertTrue(sessionDispatcher.hookRan, "The subscription should have been left while the failure was handed on")
        assertTrue(subscriber.isCancelled, "The subscription should have been left")
    }

    /**
     * Runs everything on [delegate], and calls [onDispatchWhileWatchedJobRuns] once, when a coroutine is dispatched
     * from within the coroutine of [watchedJob].
     */
    @OptIn(InternalCoroutinesApi::class)
    private class HookedDispatcher(private val delegate: TestDispatcher) : CoroutineDispatcher(), Delay {
        var watchedJob: Job? = null
        var onDispatchWhileWatchedJobRuns: () -> Unit = {}
        var hookRan = false
        private var watchedJobRuns = false

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (watchedJobRuns && !hookRan) {
                hookRan = true
                onDispatchWhileWatchedJobRuns()
            }

            val runsWatchedJob = watchedJob != null && context[Job] === watchedJob
            delegate.dispatch(context) {
                watchedJobRuns = runsWatchedJob
                try {
                    block.run()
                } finally {
                    watchedJobRuns = false
                }
            }
        }

        override fun scheduleResumeAfterDelay(timeMillis: Long, continuation: CancellableContinuation<Unit>) =
            delegate.scheduleResumeAfterDelay(timeMillis, continuation)

        override fun invokeOnTimeout(timeMillis: Long, block: Runnable, context: CoroutineContext): DisposableHandle =
            delegate.invokeOnTimeout(timeMillis, block, context)
    }

    private class FakeWebSocketClient : WebSocketClient {
        val incomingFrames = Channel<WebSocketFrame>(Channel.UNLIMITED)

        override val supportsCustomHeaders: Boolean = false

        override suspend fun connect(
            url: String,
            protocols: List<String>,
            headers: Map<String, String>
        ): WebSocketConnection = FakeWebSocketConnection(url, incomingFrames)
    }

    private class FakeWebSocketConnection(
        override val url: String,
        private val frames: Channel<WebSocketFrame>
    ) : WebSocketConnection {
        override val protocol: String? = null

        override val canSend: Boolean = true

        override val incomingFrames = frames.receiveAsFlow()

        override suspend fun sendText(frameText: String) {
            if (frameText.startsWith("CONNECT") || frameText.startsWith("STOMP")) {
                frames.send(WebSocketFrame.Text("CONNECTED\nversion:1.2\n\n\u0000"))
            }
        }

        override suspend fun sendBinary(frameData: ByteString) = Unit

        override suspend fun close(code: Int, reason: String?) = Unit
    }
}
