package de.tum.informatics.www1.artemis.native_app.core.ui.share

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Looper
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfShareFiles
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class ServerFileShareTest {

    private val application: Application = ApplicationProvider.getApplicationContext()
    private val content = byteArrayOf(1, 2, 3, 4)
    private val path = "/api/core/files/courses/3/conversations/275"

    // The share sheet is opened from an activity
    private lateinit var activity: Activity
    private val lifecycleOwner = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this)
    }
    private val lifecycle get() = lifecycleOwner.lifecycle

    private lateinit var server: HttpServer
    private val serverUrl: String get() = "http://127.0.0.1:${server.address.port}"

    @Before
    fun setUp() {
        clearFileProviderRoots()
        activity = Robolectric.buildActivity(Activity::class.java).get()
        lifecycle.currentState = Lifecycle.State.RESUMED
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        shadowOf(MimeTypeMap.getSingleton()).addExtensionMimeTypeMapping("png", "image/png")
    }

    @After
    fun tearDown() {
        server.stop(0)
        File(application.cacheDir, PdfShareFiles.SHARE_DIRECTORY).deleteRecursively()
        clearFileProviderRoots()
    }

    // FileProvider caches its roots in a static map, but Robolectric gives every test its own cache directory
    private fun clearFileProviderRoots() {
        val roots = ReflectionHelpers.getStaticField<HashMap<*, *>>(FileProvider::class.java, "sCache")
        synchronized(roots) { roots.clear() }
    }

    @Test
    fun `the unchanged file is shared with its name and type`() {
        var cookie: String? = null
        server.createContext(path) { exchange ->
            cookie = exchange.requestHeaders.getFirst("Cookie")
            exchange.sendResponseHeaders(200, content.size.toLong())
            exchange.responseBody.use { it.write(content) }
        }

        share("a81f.png", name = "Holiday photo")

        val (send, uri) = sharedFile()
        assertEquals("image/png", send.type)
        assertEquals("Holiday photo.png", uri.lastPathSegment)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(uri, send.clipData!!.getItemAt(0).uri)
        assertArrayEquals(content, application.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
        assertEquals("jwt=token", cookie)
        assertNoTemporaryFiles()
    }

    @Test
    fun `a name cannot leave the share directory and an unknown type is shared as such`() {
        respond(200)

        share("a81f", name = "../../evil.png")

        val (send, uri) = sharedFile()
        assertEquals("application/octet-stream", send.type)
        assertEquals("evil.png", uri.lastPathSegment)
        assertTrue(uri.path!!.startsWith("/cache/${PdfShareFiles.SHARE_DIRECTORY}/"))
    }

    @Test
    fun `an error of the server shares nothing and leaves no file`() {
        respond(403)

        assertThrows(IOException::class.java) { share("a.png", name = "a.png") }

        assertNull(shadowOf(application).nextStartedActivity)
        assertNoTemporaryFiles()
    }

    @Test
    fun `the cookie is not sent to another origin`() {
        var foreignCookie: String? = null
        val received = CountDownLatch(1)
        val foreign = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        foreign.createContext("/a.png") { exchange ->
            foreignCookie = exchange.requestHeaders.getFirst("Cookie")
            exchange.sendResponseHeaders(200, content.size.toLong())
            exchange.responseBody.use { it.write(content) }
            received.countDown()
        }
        foreign.start()
        server.createContext(path) { exchange ->
            exchange.responseHeaders.add("Location", "http://127.0.0.1:${foreign.address.port}/a.png")
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }

        try {
            share("a.png", name = "a.png")
        } finally {
            foreign.stop(0)
        }

        assertEquals(0L, received.count)
        assertNull(foreignCookie)
    }

    @Test
    fun `the share sheet waits until the user is back in the app`() {
        respond(200)
        lifecycle.currentState = Lifecycle.State.CREATED

        val sharing = CoroutineScope(Dispatchers.Default).async {
            ServerFileShare.share(activity, lifecycle, serverFile("a.png"), "a.png", serverUrl, "token")
        }
        val sharedCopies = File(application.cacheDir, PdfShareFiles.SHARE_DIRECTORY)
        waitFor { sharedCopies.walk().any { it.isFile } && temporaryFiles().isEmpty() }
        repeat(10) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertNull(shadowOf(application).peekNextStartedActivity())

        lifecycle.currentState = Lifecycle.State.RESUMED
        waitFor { sharing.isCompleted }

        assertEquals("a.png", sharedFile().second.lastPathSegment)
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition()) {
            assertTrue("Timeout", System.nanoTime() < deadline)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
    }

    // The client reads the response on its own thread, which a cancelled caller does not wait for
    @Test
    fun `cancelling right before the file is created shares nothing and leaves no file`() {
        respond(200)
        val opening = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val clientThread = AtomicReference<Thread>()
        val created = AtomicReference<File>()

        runBlocking {
            val job = CoroutineScope(Dispatchers.Default).launch {
                ServerFileShare.share(activity, lifecycle, serverFile("a.png"), "a.png", serverUrl, "token") { file ->
                    clientThread.set(Thread.currentThread())
                    opening.countDown()
                    proceed.awaitUninterruptibly()
                    file.outputStream().also { created.set(file) }
                }
            }
            assertTrue(opening.await(10, TimeUnit.SECONDS))
            job.cancelAndJoin()
        }
        proceed.countDown()
        awaitIdle(clientThread.get()) { created.get() != null }

        assertFalse("The file was created after the caller was gone and has to be deleted", created.get().exists())
        assertNoTemporaryFiles()
        assertNull(shadowOf(application).nextStartedActivity)
    }

    private fun CountDownLatch.awaitUninterruptibly() {
        var isInterrupted = false
        while (count > 0) {
            try {
                await(10, TimeUnit.SECONDS)
            } catch (_: InterruptedException) {
                isInterrupted = true
            }
        }
        if (isInterrupted) Thread.currentThread().interrupt()
    }

    /** Waits until the client is done with the response, its thread then waits for further work. */
    private fun awaitIdle(thread: Thread, isStarted: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!isStarted() || thread.stackTrace.any { it.className.startsWith(ServerFileShare::class.java.name) }) {
            assertTrue("The client did not finish", System.nanoTime() < deadline)
            Thread.sleep(10)
        }
    }

    private fun respond(status: Int) {
        server.createContext(path) { exchange ->
            exchange.sendResponseHeaders(status, content.size.toLong())
            exchange.responseBody.use { it.write(content) }
        }
    }

    private fun share(fileName: String, name: String) = runBlocking {
        ServerFileShare.share(
            context = activity,
            lifecycle = lifecycle,
            file = serverFile(fileName),
            name = name,
            serverUrl = serverUrl,
            authToken = "token"
        )
    }

    private fun serverFile(fileName: String) = ServerFile.of("$serverUrl$path/$fileName", serverUrl)!!

    private fun sharedFile(): Pair<Intent, Uri> {
        val chooser = shadowOf(application).nextStartedActivity
        assertNotNull("No activity was started", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        assertTrue(chooser.hasExtra(Intent.EXTRA_EXCLUDE_COMPONENTS))
        val send = IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals(Intent.ACTION_SEND, send.action)
        return send to IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)!!
    }

    private fun temporaryFiles(): List<File> =
        application.cacheDir.listFiles().orEmpty().filter { it.name.endsWith(".download") }

    private fun assertNoTemporaryFiles() = assertEquals(emptyList<File>(), temporaryFiles())
}
