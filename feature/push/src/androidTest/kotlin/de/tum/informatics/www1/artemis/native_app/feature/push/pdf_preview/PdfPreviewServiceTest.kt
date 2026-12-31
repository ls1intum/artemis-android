package de.tum.informatics.www1.artemis.native_app.feature.push.pdf_preview

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.IsolatedNotificationPdfPreviews
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.PdfPreviewService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.pdf_preview.PdfPreviewWorkers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.Executor
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Renders real pdfs in real isolated processes on a device.
 */
@RunWith(AndroidJUnit4::class)
class PdfPreviewServiceTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private val token = SessionToken("https://artemis.example.com/", "alice", 1)

    private val root = File(context.cacheDir, "pdf-preview-test-${UUID.randomUUID()}")

    private val outputs = File(context.cacheDir, "pdf-preview-output-${UUID.randomUUID()}").apply { mkdirs() }

    private val workers = SwitchableWorkers(context)

    private var pdfBytes: ByteArray? = null

    private fun previews(deadlineMillis: Long = 8_000L) = IsolatedNotificationPdfPreviews(
        pdfRoot = root,
        download = { _, _ -> pdfBytes },
        workers = workers,
        deadlineMillis = deadlineMillis
    )

    @After
    fun tearDown() {
        workers.release()
        root.deleteRecursively()
        outputs.deleteRecursively()
    }

    @Test
    fun theWorkerIsDeclaredIsolatedNotExportedInAProcessOfItsOwn() {
        // The tests never run in the app, which a user may be signed in to.
        assertNotEquals("de.tum.cit.aet.artemis", context.packageName)
        val info = context.packageManager.getServiceInfo(ComponentName(context, PdfPreviewService::class.java), 0)

        assertTrue(info.flags and ServiceInfo.FLAG_ISOLATED_PROCESS != 0)
        assertFalse(info.exported)
        assertTrue(info.processName, info.processName.endsWith(":pdf_preview"))
    }

    @Test
    fun theWorkerRunsInAnIsolatedProcessOfItsOwn() = runBlocking {
        workers.service = ProcessReportingPdfPreviewService::class.java
        pdfBytes = pdf(Page(200, 100) {})
        val output = output()

        assertTrue(previews().render(token, "a.pdf", output))

        val (pid, uid, isIsolated) = output.readText().split(' ')
        assertNotEquals(Process.myPid(), pid.toInt())
        assertNotEquals(Process.myUid(), uid.toInt())
        assertEquals("true", isIsolated)
    }

    @Test
    fun theFirstPageIsRenderedOnWhiteKeepingItsAspect() = runBlocking {
        // The left half of the first page is red, the second page is blue.
        pdfBytes = pdf(
            Page(300, 200) { canvas -> canvas.drawRect(0f, 0f, 150f, 200f, fill(Color.RED)) },
            Page(300, 200) { canvas -> canvas.drawColor(Color.BLUE) }
        )
        val output = output()

        assertTrue(previews().render(token, "a.pdf", output))

        val preview: Bitmap? = BitmapFactory.decodeFile(output.path)
        assertNotNull(preview)
        preview!!
        assertEquals(1024, preview.width)
        assertEquals(683, preview.height)
        assertColor(Color.RED, preview.getPixel(256, 341))
        assertColor(Color.WHITE, preview.getPixel(768, 341))
        assertEquals(emptyList<File>(), pdfFiles())
    }

    @Test
    fun portraitAndExtremePagesKeepTheirAspect() = runBlocking {
        val previews = previews()
        listOf(Page(200, 300) {} to (683 to 1024), Page(2000, 4) {} to (1024 to 2)).forEach { (page, size) ->
            pdfBytes = pdf(page)
            val output = output()

            assertTrue(previews.render(token, "a.pdf", output))

            val preview = BitmapFactory.decodeFile(output.path)
            assertEquals(size, preview.width to preview.height)
        }
    }

    @Test
    fun malformedEncryptedAndEmptyPdfsGiveNoPreviewAndLeaveNoDescriptorOpen() = runBlocking {
        val previews = previews()
        val encrypted = InstrumentationRegistry.getInstrumentation().context.assets.open("encrypted.pdf").use { it.readBytes() }
        val malformed = "%PDF-1.7\n".toByteArray() + ByteArray(4096) { index -> (index * 31).toByte() }
        val noPages = "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[]/Count 0>>endobj\n" +
                "trailer<</Root 1 0 R>>\n%%EOF\n"
        // Warmed up, so that the threads of the app side are not counted as leaked descriptors.
        pdfBytes = pdf(Page(10, 10) {})
        assertTrue(previews.render(token, "a.pdf", output()))
        val openDescriptors = openDescriptorCount()

        listOf(encrypted, malformed, noPages.toByteArray()).forEach { bytes ->
            pdfBytes = bytes
            assertFalse(previews.render(token, "a.pdf", output()))
        }

        assertTrue(openDescriptorCount() <= openDescriptors)
        assertEquals(emptyList<File>(), pdfFiles())
    }

    @Test
    fun aCrashOfTheWorkerLeavesTheAppAndTheNextRenderSucceeds() = runBlocking {
        val previews = previews()
        pdfBytes = pdf(Page(200, 100) {})
        workers.service = CrashingPdfPreviewService::class.java

        assertFalse(previews.render(token, "a.pdf", output()))

        workers.service = PdfPreviewService::class.java
        assertTrue(previews.render(token, "a.pdf", output()))
    }

    @Test
    fun aStalledRenderIsEndedByTheWatchdogAndTheNextRenderSucceeds() = runBlocking {
        val previews = previews(deadlineMillis = 8_000L)
        pdfBytes = pdf(Page(200, 100) {})
        workers.service = StallingPdfPreviewService::class.java

        val started = System.nanoTime()
        assertFalse(previews.render(token, "a.pdf", output()))
        // The watchdog of the worker ends it after 1.5 s, long before the app would give up.
        val elapsedMillis = (System.nanoTime() - started) / 1_000_000
        assertTrue("took $elapsedMillis ms", elapsedMillis < 5_000L)

        workers.service = PdfPreviewService::class.java
        assertTrue(previews.render(token, "a.pdf", output()))
    }

    @Test
    fun aReplyAfterTheTimeoutIsIgnoredAndTheNextRenderWaitsUntilTheLateWorkerDied() = runBlocking {
        // Long enough to start a process, shorter than the slow worker, which the test keeps alive after the timeout.
        val previews = previews(deadlineMillis = 3_000L)
        pdfBytes = pdf(Page(200, 100) { canvas -> canvas.drawColor(Color.RED) })
        workers.service = SlowPdfPreviewService::class.java
        workers.keepAlive = true
        val late = output()

        assertFalse(previews.render(token, "a.pdf", late))

        workers.service = PdfPreviewService::class.java
        workers.keepAlive = false
        val output = output()
        val next = async(Dispatchers.Default) {
            pdfBytes = pdf(Page(200, 100) { canvas -> canvas.drawColor(Color.BLUE) })
            previews.render(token, "a.pdf", output)
        }
        // The late worker writes its preview and then replies.
        val started = System.nanoTime()
        while (late.length() == 0L) {
            assertTrue("the late worker never rendered", System.nanoTime() - started < 5_000_000_000L)
            delay(20L)
        }
        delay(300L)

        // Its reply ended no render, and no worker is started while it lives.
        assertFalse(next.isCompleted)
        assertEquals(1, workers.binds)
        workers.release()

        assertTrue(next.await())
        assertColor(Color.BLUE, BitmapFactory.decodeFile(output.path).getPixel(512, 256))
        assertEquals(2, workers.binds)
    }

    @Test
    fun theWorkerClosesItsDescriptorsAfterASuccessAndAFailure() = runBlocking {
        val previews = previews()
        workers.service = DescriptorReportingPdfPreviewService::class.java
        workers.keepAlive = true
        val malformed = "%PDF-1.7\n".toByteArray() + ByteArray(4096) { index -> (index * 31).toByte() }

        listOf(pdf(Page(200, 100) {}) to true, malformed to false).forEach { (bytes, isRendered) ->
            pdfBytes = bytes
            assertEquals(isRendered, previews.render(token, "a.pdf", output()))

            // Asked inside the worker, which the test keeps bound after the render.
            val (received, open, targets) = workers.queryDescriptors()
            assertEquals(2, received)
            assertEquals("left open after a render that gave $isRendered: $targets", 0, open)
            workers.release()
        }
    }

    private fun output(): File = File(outputs, "${UUID.randomUUID()}.jpg.tmp")

    private fun pdfFiles(): List<File> = root.walkBottomUp().filter { it.isFile }.toList()

    private fun openDescriptorCount(): Int = File("/proc/self/fd").list()?.size ?: 0

    private class Page(val width: Int, val height: Int, val draw: (Canvas) -> Unit)

    private fun pdf(vararg pages: Page): ByteArray {
        val document = PdfDocument()
        try {
            pages.forEachIndexed { index, page ->
                val pdfPage = document.startPage(PdfDocument.PageInfo.Builder(page.width, page.height, index + 1).create())
                page.draw(pdfPage.canvas)
                document.finishPage(pdfPage)
            }
            return ByteArrayOutputStream().also(document::writeTo).toByteArray()
        } finally {
            document.close()
        }
    }

    private fun fill(color: Int) = Paint().apply { this.color = color }

    /**
     * A jpeg changes colours slightly.
     */
    private fun assertColor(expected: Int, actual: Int) {
        val distance = listOf(Color::red, Color::green, Color::blue).maxOf { channel -> kotlin.math.abs(channel(expected) - channel(actual)) }
        assertTrue("expected ${Integer.toHexString(expected)}, was ${Integer.toHexString(actual)}", distance < 24)
    }

    /**
     * Binds the workers of the service that the test chooses, and if asked keeps the last one alive with a binding of
     * its own until it is released.
     */
    private class SwitchableWorkers(private val context: Context) : PdfPreviewWorkers {
        var service: Class<out PdfPreviewService> = PdfPreviewService::class.java

        var keepAlive = false

        @Volatile
        var binds = 0

        private val bound = mutableMapOf<ServiceConnection, PdfPreviewWorkers>()

        private var keeper: KeepAliveConnection? = null

        override fun bind(instanceName: String, executor: Executor, connection: ServiceConnection): Boolean {
            val workers = PdfPreviewWorkers.isolated(context, service)
            synchronized(bound) { bound[connection] = workers }
            binds++
            val isBound = workers.bind(instanceName, executor, connection)
            if (isBound && keepAlive) {
                // The same instance name binds the same process.
                val keeper = KeepAliveConnection()
                assertTrue(context.bindIsolatedService(Intent(context, service).setAction(DescriptorReportingPdfPreviewService.ACTION_QUERY), Context.BIND_AUTO_CREATE, instanceName, executor, keeper))
                this.keeper = keeper
            }
            return isBound
        }

        override fun unbind(connection: ServiceConnection) {
            synchronized(bound) { bound.remove(connection) }?.unbind(connection)
        }

        fun queryDescriptors(): Triple<Int, Int, String?> {
            val binder = required(keeper).binder.poll(5, TimeUnit.SECONDS)
            val replies = LinkedBlockingQueue<Triple<Int, Int, String?>>()
            val thread = HandlerThread("query").apply { start() }
            try {
                val replyTo = Messenger(
                    Handler(thread.looper) { message ->
                        replies.add(Triple(message.arg1, message.arg2, message.data.getString(DescriptorReportingPdfPreviewService.KEY_OPEN)))
                    }
                )
                Messenger(required(binder)).send(
                    Message.obtain(null, DescriptorReportingPdfPreviewService.MSG_QUERY).apply { this.replyTo = replyTo }
                )
                return required(replies.poll(5, TimeUnit.SECONDS))
            } finally {
                thread.quitSafely()
            }
        }

        fun release() {
            keeper?.let(context::unbindService)
            keeper = null
        }

        private fun <T> required(value: T?): T {
            assertTrue(value != null)
            return value!!
        }
    }

    private class KeepAliveConnection : ServiceConnection {
        val binder = LinkedBlockingQueue<IBinder>()

        override fun onServiceConnected(name: ComponentName?, service: IBinder) {
            binder.add(service)
        }

        override fun onServiceDisconnected(name: ComponentName?) = Unit
    }
}
