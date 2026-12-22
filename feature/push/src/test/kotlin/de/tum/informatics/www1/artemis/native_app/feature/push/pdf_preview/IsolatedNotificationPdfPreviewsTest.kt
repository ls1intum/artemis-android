package de.tum.informatics.www1.artemis.native_app.feature.push.pdf_preview

import android.content.ComponentName
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.ParcelFileDescriptor
import androidx.core.os.BundleCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.IsolatedNotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.PdfPreviewProtocol
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.PdfPreviewWorkers
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationImageFiles
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IsolatedNotificationPdfPreviewsTest {

    private val root: File = Files.createTempDirectory("notification-pdf-test").toFile()

    private val outputs: File = Files.createTempDirectory("notification-pdf-output-test").toFile()

    private val workers = FakeWorkers()

    private val downloads = CopyOnWriteArrayList<String>()

    private var pdfBytes: ByteArray? = PDF

    private var writePdf: (File, ByteArray) -> Unit = { file, bytes -> file.writeBytes(bytes) }

    private val previews = IsolatedNotificationPdfPreviews(
        pdfRoot = root,
        download = { accountScope, _ ->
            downloads += accountScope
            pdfBytes
        },
        workers = workers,
        deadlineMillis = DEADLINE_MILLIS,
        writePdf = { file, bytes -> writePdf(file, bytes) }
    )

    @After
    fun tearDown() {
        workers.close()
        root.deleteRecursively()
        outputs.deleteRecursively()
    }

    @Test
    fun `a reply that the page was rendered gives the preview, and every file and descriptor is closed`() = runBlocking {
        val output = File(outputs, "a.jpg.tmp")
        val render = startRender(output = output)
        val request = workers.nextRequest()

        // The worker gets the downloaded pdf to read and the partial file to write, nothing else.
        assertEquals(setOf(PdfPreviewProtocol.KEY_OPERATION, PdfPreviewProtocol.KEY_PDF, PdfPreviewProtocol.KEY_OUTPUT), request.data.keySet())
        assertTrue(ParcelFileDescriptor.AutoCloseInputStream(request.pdf.dup()).use { it.readBytes() }.contentEquals(PDF))
        FileOutputStream(request.output.fileDescriptor).write(JPEG)
        request.reply(ok = true)

        assertTrue(render.await())
        assertTrue(output.readBytes().contentEquals(JPEG))
        assertTrue(request.pdf.isClosed())
        assertTrue(request.output.isClosed())
        assertEquals(1, workers.unbinds.size)
        assertEquals(emptyList(), root.walkBottomUp().filter { it.isFile }.toList())
    }

    @Test
    fun `every worker gets an instance name of its own that the system accepts`() = runBlocking {
        repeat(2) {
            val render = startRender()
            workers.nextRequest().reply(ok = true)
            assertTrue(render.await())
        }

        // The system only accepts letters, digits, underscores and dots.
        assertTrue(workers.instanceNames.all { name -> name.matches(Regex("[A-Za-z0-9_.]+")) }, workers.instanceNames.toString())
        assertEquals(2, workers.instanceNames.toSet().size)
    }

    @Test
    fun `a failed render gives no preview`() = runBlocking {
        val render = startRender()
        workers.nextRequest().reply(ok = false)

        assertFalse(render.await())
        assertEquals(1, workers.unbinds.size)
        assertEquals(emptyList(), root.walkBottomUp().filter { it.isFile }.toList())
    }

    @Test
    fun `nothing is started without a pdf`() = runBlocking {
        pdfBytes = null

        assertFalse(startRender().await())
        assertEquals(0, workers.binds.get())
    }

    @Test
    fun `a render of an account that is not signed in anymore does not use the login of another one`() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            repeat(2) { server.enqueue(MockResponse.Builder().code(404).build()) }
            val serverUrl = server.url("/").toString()
            val previews = IsolatedNotificationPdfPreviews.of(
                context = ApplicationProvider.getApplicationContext(),
                serverConfigurationService = mockk { every { this@mockk.serverUrl } returns flowOf(serverUrl) },
                accountService = mockk { every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("token", "bob")) }
            )

            assertFalse(previews.render(notificationAccountScope("alice", serverUrl), "/api/core/files/a.pdf", File(outputs, "a.jpg.tmp")))
            assertEquals(0, server.requestCount)

            // The signed-in account itself downloads, here a file that is missing.
            assertFalse(previews.render(notificationAccountScope("bob", serverUrl), "/api/core/files/a.pdf", File(outputs, "b.jpg.tmp")))
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun `a pdf that cannot be written is deleted at once and swept like any other file`() = runBlocking {
        var failed: File? = null
        writePdf = { file, bytes ->
            // Half of it is written before the storage is full.
            file.writeBytes(bytes.copyOf(bytes.size / 2))
            failed = file
            throw IOException("no space left")
        }

        assertFalse(startRender().await())
        val file = assertNotNull(failed)
        assertFalse(file.exists())
        assertEquals(0, workers.binds.get())

        // A file of that name later is not taken for one in use.
        file.writeBytes(PDF)
        file.setLastModified(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(2))
        writePdf = { target, bytes -> target.writeBytes(bytes) }
        val render = startRender()
        workers.nextRequest().reply(ok = true)
        assertTrue(render.await())
        assertFalse(file.exists())
    }

    @Test
    fun `a worker that cannot be bound or gives no binding gives no preview`() = runBlocking {
        workers.bindResult = false
        assertFalse(startRender().await())
        // Also a refused binding is released.
        assertEquals(1, workers.unbinds.size)

        workers.bindResult = true
        workers.onBind = { connection, executor -> executor.execute { connection.onNullBinding(NAME) } }
        assertFalse(startRender().await())
        assertEquals(2, workers.unbinds.size)
    }

    @Test
    fun `a worker that dies gives no preview, and the next render needs no wait`() = runBlocking {
        val render = startRender()
        val request = workers.nextRequest()
        // The binder dies first, then the framework tells the connection.
        request.binder.die()
        request.connection.onServiceDisconnected(NAME)

        assertFalse(render.await())

        val next = startRender()
        workers.nextRequest().reply(ok = true)
        assertTrue(next.await())
    }

    @Test
    fun `a reply after the timeout is ignored and the next worker waits for the death of the previous one`() = runBlocking {
        val first = startRender()
        val firstRequest = workers.nextRequest()
        assertFalse(first.await())

        val second = startRender()
        // No new worker while the old one may still run.
        assertNull(workers.requests.poll(DEADLINE_MILLIS / 2, TimeUnit.MILLISECONDS))
        firstRequest.binder.die()
        val secondRequest = workers.nextRequest()
        // The late reply of the first operation does not complete the second one.
        firstRequest.reply(ok = true)
        assertNull(workers.requests.poll(DEADLINE_MILLIS / 2, TimeUnit.MILLISECONDS))
        assertFalse(second.isCompleted)
        secondRequest.reply(ok = true)

        assertTrue(second.await())
    }

    @Test
    fun `a binding that dies while its worker lives ends the render, the next one waits for the death of the worker`() = runBlocking {
        val render = startRender()
        val request = workers.nextRequest()
        // The order of the framework when it tears a binding down, without the death of the binder.
        request.connection.onServiceDisconnected(NAME)
        request.connection.onBindingDied(NAME)

        assertFalse(render.await())
        assertEquals(1, workers.unbinds.size)

        val next = startRender()
        // The process of the worker may still render.
        assertNull(workers.requests.poll(DEADLINE_MILLIS / 2, TimeUnit.MILLISECONDS))
        request.binder.die()
        workers.nextRequest().reply(ok = true)
        assertTrue(next.await())
    }

    @Test
    fun `a render that waited for its turn is not started once previews were disabled, also if the death comes later`() = runBlocking {
        val first = startRender()
        val firstRequest = workers.nextRequest()
        assertFalse(first.await())

        // The second render gives up waiting for the death and disables the previews, the third one waits behind it.
        val second = startRender()
        val third = startRender()
        assertFalse(second.await())
        firstRequest.binder.die()

        assertFalse(third.await())
        assertNull(workers.requests.poll(DEADLINE_MILLIS / 2, TimeUnit.MILLISECONDS))
        assertEquals(1, workers.binds.get())
    }

    @Test
    fun `deleting an account ends its renders that wait for their turn, a new account renders`() = runBlocking {
        val first = startRender(accountScope = "alice")
        val firstRequest = workers.nextRequest()
        val queued = listOf(startRender(accountScope = "alice"), startRender(accountScope = "alice"))
        // The queued renders wait for the lock, none of them downloaded yet.
        assertNull(workers.requests.poll(DEADLINE_MILLIS / 4, TimeUnit.MILLISECONDS))
        assertEquals(listOf("alice"), downloads.toList())

        previews.deleteAccount("alice")
        val adopted = startRender(accountScope = "bob")
        // The worker of the deleted account replies late and ends, only then the next worker starts.
        firstRequest.reply(ok = true)
        firstRequest.binder.die()

        assertFalse(first.await())
        queued.forEach { render -> assertFalse(render.await()) }
        workers.nextRequest().reply(ok = true)
        assertTrue(adopted.await())
        // Nothing was downloaded for the deleted account, and its folder was not created again.
        assertEquals(listOf("alice", "bob"), downloads.toList())
        assertFalse(File(root, NotificationImageFiles.folderName("alice")).exists())
        assertEquals(2, workers.binds.get())
    }

    @Test
    fun `previews are disabled for the process if a timed out worker never dies`() = runBlocking {
        assertFalse(startRender().await().also { workers.nextRequest() })
        val bindsAfterTimeout = workers.binds.get()

        // The death stays unconfirmed for every following build.
        assertFalse(startRender().await())
        assertFalse(startRender().await())
        assertFalse(startRender().await())

        assertEquals(bindsAfterTimeout, workers.binds.get())
    }

    @Test
    fun `a timeout before the worker got the pdf needs no wait for its death`() = runBlocking {
        workers.onBind = { _, _ -> }
        assertFalse(startRender().await())

        workers.onBind = workers.connectImmediately
        val next = startRender()
        workers.nextRequest().reply(ok = true)
        assertTrue(next.await())
    }

    @Test
    fun `a cancelled render releases its worker and the next one waits for its death`() = runBlocking {
        val render = startRender()
        val request = workers.nextRequest()
        render.cancel()
        assertFailsWith<CancellationException> { render.await() }
        assertEquals(1, workers.unbinds.size)
        assertTrue(request.pdf.isClosed())

        val next = startRender()
        assertNull(workers.requests.poll(DEADLINE_MILLIS / 2, TimeUnit.MILLISECONDS))
        request.binder.die()
        workers.nextRequest().reply(ok = true)
        assertTrue(next.await())
    }

    @Test
    fun `renders run one after the other`() = runBlocking {
        val first = startRender()
        val firstRequest = workers.nextRequest()
        val second = startRender()

        assertNull(workers.requests.poll(DEADLINE_MILLIS / 3, TimeUnit.MILLISECONDS))
        firstRequest.reply(ok = true)
        workers.nextRequest().reply(ok = true)

        assertTrue(first.await())
        assertTrue(second.await())
    }

    @Test
    fun `deleting an account ends its render and deletes its pdfs, also recent ones`() = runBlocking {
        val render = startRender(accountScope = "alice")
        val request = workers.nextRequest()
        val pdfs = root.walkBottomUp().filter { it.isFile }.toList()
        assertEquals(1, pdfs.size)
        val otherAccount = File(root, "other/kept.pdf").apply { parentFile!!.mkdirs(); writeBytes(PDF) }

        previews.deleteAccount("alice")
        request.reply(ok = true)

        assertFalse(render.await())
        assertFalse(pdfs.single().exists())
        assertTrue(otherAccount.exists())
    }

    @Test
    fun `old pdfs are swept before a render, active and recent ones are kept`() = runBlocking {
        val old = File(root, "folder/old.pdf").apply { parentFile!!.mkdirs(); writeBytes(PDF) }
        old.setLastModified(System.currentTimeMillis() - TimeUnit.HOURS.toMillis(2))
        val recent = File(root, "folder/recent.pdf").apply { writeBytes(PDF) }

        val render = startRender()
        workers.nextRequest().reply(ok = true)
        assertTrue(render.await())

        assertFalse(old.exists())
        assertTrue(recent.exists())
    }

    private fun startRender(
        accountScope: String = "scope",
        output: File = File(outputs, "${System.nanoTime()}.jpg.tmp")
    ): Deferred<Boolean> = kotlinx.coroutines.GlobalScope.async(Dispatchers.Default, start = CoroutineStart.DEFAULT) {
        previews.render(accountScope, "/api/core/files/a.pdf", output)
    }

    private fun ParcelFileDescriptor.isClosed(): Boolean = !fileDescriptor.valid()

    /**
     * A request as the worker received it.
     */
    private class Request(
        val data: Bundle,
        val replyTo: Messenger,
        val connection: ServiceConnection,
        val binder: WorkerBinder
    ) {
        val operation: Long = data.getLong(PdfPreviewProtocol.KEY_OPERATION)

        val pdf: ParcelFileDescriptor = assertNotNull(BundleCompat.getParcelable(data, PdfPreviewProtocol.KEY_PDF, ParcelFileDescriptor::class.java))

        val output: ParcelFileDescriptor = assertNotNull(BundleCompat.getParcelable(data, PdfPreviewProtocol.KEY_OUTPUT, ParcelFileDescriptor::class.java))

        fun reply(ok: Boolean) {
            val message = Message.obtain(null, PdfPreviewProtocol.MSG_RESULT)
            message.arg1 = if (ok) PdfPreviewProtocol.RESULT_OK else PdfPreviewProtocol.RESULT_FAILED
            message.data = Bundle().apply { putLong(PdfPreviewProtocol.KEY_OPERATION, operation) }
            replyTo.send(message)
        }
    }

    /**
     * The binder of a worker, whose death the test decides. A binder in the same process never dies by itself.
     */
    private class WorkerBinder(private val binder: IBinder) : IBinder by binder {
        private val recipients = CopyOnWriteArrayList<IBinder.DeathRecipient>()

        override fun linkToDeath(recipient: IBinder.DeathRecipient, flags: Int) {
            recipients += recipient
        }

        override fun unlinkToDeath(recipient: IBinder.DeathRecipient, flags: Int): Boolean = recipients.remove(recipient)

        fun die() {
            recipients.forEach { recipient -> recipient.binderDied() }
        }
    }

    private class FakeWorkers : PdfPreviewWorkers {

        private val thread = HandlerThread("fake-pdf-worker").apply { start() }

        val requests = LinkedBlockingQueue<Request>()

        val binds = AtomicInteger()

        val instanceNames = CopyOnWriteArrayList<String>()

        val unbinds = CopyOnWriteArrayList<ServiceConnection>()

        var bindResult = true

        private var current: ServiceConnection? = null

        val connectImmediately: (ServiceConnection, Executor) -> Unit = { connection, executor ->
            lateinit var binder: WorkerBinder
            val messenger = Messenger(Handler(thread.looper) { message ->
                if (message.what == PdfPreviewProtocol.MSG_RENDER) {
                    requests.add(Request(Bundle(message.data), message.replyTo, connection, binder))
                }
                true
            })
            binder = WorkerBinder(messenger.binder)
            executor.execute { connection.onServiceConnected(NAME, binder) }
        }

        var onBind: (ServiceConnection, Executor) -> Unit = connectImmediately

        override fun bind(instanceName: String, executor: Executor, connection: ServiceConnection): Boolean {
            binds.incrementAndGet()
            instanceNames += instanceName
            current = connection
            if (!bindResult) return false
            onBind(connection, executor)
            return true
        }

        override fun unbind(connection: ServiceConnection) {
            unbinds += connection
        }

        fun nextRequest(): Request = assertNotNull(requests.poll(5, TimeUnit.SECONDS), "no request reached the worker")

        fun close() {
            thread.quitSafely()
        }
    }

    private companion object {
        const val DEADLINE_MILLIS = 1_000L

        val NAME = ComponentName("test", "worker")

        val PDF = "%PDF-1.7\n%%EOF\n".toByteArray()

        val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte())
    }
}
