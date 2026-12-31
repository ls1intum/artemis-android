package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.resetMain
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Category(UnitTest::class)
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class ReviewImageProviderTest {
    @org.junit.Before fun setMain() { kotlinx.coroutines.Dispatchers.setMain(kotlinx.coroutines.test.UnconfinedTestDispatcher()) }
    @org.junit.After fun resetMain() { kotlinx.coroutines.Dispatchers.resetMain() }

    private val context: android.content.Context = ApplicationProvider.getApplicationContext()

    // Coil 2 takes its default interceptor dispatcher from Dispatchers.Main only once per class loader. If an earlier test in
    // the same Robolectric sandbox used Coil 2 before setMain, that default is the real main looper, which runBlocking
    // here blocks, so the request would never finish. The test main dispatcher is therefore set on every request.
    private fun coil2Request(data: String) = coil.request.ImageRequest.Builder(context)
        .data(data)
        .interceptorDispatcher(kotlinx.coroutines.Dispatchers.Main.immediate)
        .build()
    private val image = javaClass.getResourceAsStream("/review/protected-background.png")!!.use { it.readBytes() }

    @Test(timeout = 30000) fun `same protected image is authorized anew after account and token change without shared cached pixels`() = runBlocking {
        val cookies = CopyOnWriteArrayList<String?>()
        val server = server { request ->
            cookies += request.requestHeaders.getFirst("Cookie")
            if (request.requestHeaders.getFirst("Cookie") == "jwt=account-a") respond(request, 200, image) else respond(request, 401, ByteArray(0))
        }
        var denied = 0
        val origin = "http://127.0.0.1:${server.address.port}"
        val a = ReviewImageProvider(context, ArtemisContextImpl.LoggedIn(origin, "account-a", "a")) { denied++ }
        val b = ReviewImageProvider(context, ArtemisContextImpl.LoggedIn(origin, "account-b", "b")) { denied++ }
        try {
            val loaded = a.loadArtemisImage(context, "review.png")
            assertTrue((loaded as? coil3.request.ErrorResult)?.throwable.toString(), loaded is coil3.request.SuccessResult)
            assertTrue(b.loadArtemisImage(context, "review.png") is coil3.request.ErrorResult)
            assertEquals(listOf("jwt=account-a", "jwt=account-b"), cookies)
            assertEquals(1, denied)
        } finally { a.close(); b.close(); server.stop(0) }
    }

    @Test(timeout = 30000) fun `401 signals a session failure while 403 only marks the single image as unavailable`() = runBlocking {
        val server = server { request -> respond(request, if (request.requestURI.path.endsWith("session.png")) 401 else 403, ByteArray(0)) }
        var denied = 0
        val provider = ReviewImageProvider(context, ArtemisContextImpl.LoggedIn("http://127.0.0.1:${server.address.port}", "token", "a")) { denied++ }
        try {
            assertTrue(provider.loadArtemisImage(context, "withheld.png") is coil3.request.ErrorResult)
            assertEquals(0, denied)
            assertTrue(provider.hasImageFailure.value)
            assertTrue(provider.loadArtemisImage(context, "session.png") is coil3.request.ErrorResult)
            assertEquals(1, denied)
        } finally { provider.close(); server.stop(0) }
    }

    @Test(timeout = 30000) fun `foreign image gets no cookie and protected redirect never reaches foreign image server`() = runBlocking {
        val foreignCookies = CopyOnWriteArrayList<String?>()
        var foreignCalls = 0
        val foreign = server { request -> foreignCalls++; foreignCookies += request.requestHeaders.getFirst("Cookie"); respond(request, 200, image) }
        val foreignUrl = "http://127.0.0.1:${foreign.address.port}/image.png"
        val home = server { request -> request.responseHeaders.add("Location", foreignUrl); respond(request, 302, ByteArray(0)) }
        val provider = ReviewImageProvider(context, ArtemisContextImpl.LoggedIn("http://127.0.0.1:${home.address.port}", "private-token", "a")) {}
        try {
            val external = provider.markdownImageLoader.execute(coil2Request(foreignUrl))
            assertTrue(external is coil.request.SuccessResult)
            assertEquals(listOf<String?>(null), foreignCookies)
            assertTrue(provider.loadArtemisImage(context, "redirect.png") is coil3.request.ErrorResult)
            assertEquals(1, foreignCalls)
            assertTrue(provider.hasImageFailure.value)
        } finally { provider.close(); home.stop(0); foreign.stop(0) }
    }

    @Test(timeout = 30000) fun `Markdown relative protected image uses the captured cookie and its scoped loader`() = runBlocking {
        val cookies = CopyOnWriteArrayList<String?>()
        val server = server { request -> cookies += request.requestHeaders.getFirst("Cookie"); assertEquals("/api/core/files/diagram.png", request.requestURI.path); respond(request, 200, image) }
        val provider = ReviewImageProvider(context, ArtemisContextImpl.LoggedIn("http://127.0.0.1:${server.address.port}", "markdown-account", "student")) {}
        try {
            val result = provider.markdownImageLoader.execute(coil2Request("/api/core/files/diagram.png"))
            assertTrue(result is coil.request.SuccessResult)
            assertEquals(listOf("jwt=markdown-account"), cookies)
        } finally { provider.close(); server.stop(0) }
    }

    // Closing a TLS connection writes to the network, which Android forbids on the main thread.
    @Test(timeout = 30000) fun `close shuts idle connections down away from the calling thread`() {
        val server = server { request -> respond(request, 200, image) }
        val origin = "http://127.0.0.1:${server.address.port}"
        val provider = ReviewImageProvider(context, ArtemisContextImpl.LoggedIn(origin, "token", "a")) {}
        val closingThread = CompletableFuture<Thread>()
        // The derived client shares the connection pool of the provider, so its idle connection is closed by the provider.
        val client = provider.client.newBuilder().socketFactory(RecordingSocketFactory(closingThread)).build()
        try {
            client.newCall(Request.Builder().url("$origin/review.png").build()).execute().use { it.body!!.bytes() }
            assertFalse(closingThread.isDone)
            provider.close()
            assertNotSame(Thread.currentThread(), closingThread.get(10, TimeUnit.SECONDS))
        } finally { server.stop(0) }
    }

    private class RecordingSocketFactory(private val closingThread: CompletableFuture<Thread>) : SocketFactory() {
        override fun createSocket(): Socket = object : Socket() {
            override fun close() {
                closingThread.complete(Thread.currentThread())
                super.close()
            }
        }
        override fun createSocket(host: String, port: Int): Socket = throw UnsupportedOperationException()
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = throw UnsupportedOperationException()
        override fun createSocket(host: InetAddress, port: Int): Socket = throw UnsupportedOperationException()
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = throw UnsupportedOperationException()
    }

    private fun server(handler: (com.sun.net.httpserver.HttpExchange) -> Unit): HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { request -> handler(request); request.close() }; start()
    }
    private fun respond(request: com.sun.net.httpserver.HttpExchange, status: Int, bytes: ByteArray) {
        request.responseHeaders.add("Content-Type", "image/png")
        request.sendResponseHeaders(status, bytes.size.toLong())
        request.responseBody.use { it.write(bytes) }
    }
}
