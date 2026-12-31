package de.tum.informatics.www1.artemis.native_app.core.ui.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.core.graphics.scale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.Buffer
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

/**
 * Loads an image of the Artemis server for a notification: an image in a message or the icon of a course. Only files of
 * the server are loaded, never images of other sites, which could track who read a message. The login cookie is only
 * sent to the server, redirects are only followed to files of the server, the download is bounded in time and size and the
 * image is scaled down, so that a large file cannot exhaust the memory of the app while it posts a notification.
 */
object NotificationImageLoader {

    const val MAX_BYTES: Long = 5L * 1024 * 1024

    const val MAX_PDF_BYTES: Long = 2L * 1024 * 1024

    const val MAX_SIZE_PX: Int = 1024

    private const val MAX_REDIRECTS = 3

    private const val TIMEOUT_SECONDS = 10L

    private const val FILES_PATH = "/api/core/files/"

    /**
     * A scheme, a path from the root of the server, a query or a fragment: the raw address is no name of a file.
     */
    private val NO_FILE_NAME = Regex("^([A-Za-z][A-Za-z0-9+.-]*:|[/?#])")

    private val PDF_MAGIC = "%PDF-".toByteArray(Charsets.US_ASCII)

    /**
     * @param raw the address of the image, a path from the root of the server or, like the icon of a course, a path
     * below the files of the server, e.g. "courses/3/icons/icon.png".
     * @return the address of the image on the server, null if [raw] does not name a file of the server, e.g. an image
     * of another site, another port or scheme, or a path that leaves the files of the server.
     */
    fun resolve(raw: String, serverUrl: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.startsWith("//") || trimmed.contains('\\')) return null
        val server = serverUrl.toHttpUrlOrNull() ?: return null
        val isFileName = !NO_FILE_NAME.containsMatchIn(trimmed) && !trimmed.startsWith(FILES_PATH.removePrefix("/"))
        val url = server.resolve(if (isFileName) FILES_PATH + trimmed else trimmed) ?: return null
        if (!sameMediaOrigin(serverUrl, url.toString())) return null
        // An encoded separator or a step up could leave the files once the server decodes the path.
        val rawPath = url.encodedPath
        val hasHiddenSeparator = rawPath.contains("%2f", ignoreCase = true) || rawPath.contains("%5c", ignoreCase = true)
        val leavesFiles = url.pathSegments.any { segment -> segment == ".." || segment == "." } ||
                trimmed.split('/', '?', '#').any { segment -> segment == ".." || segment == "." }
        if (hasHiddenSeparator || leavesFiles) return null
        if (!rawPath.startsWith(FILES_PATH)) return null
        return url.toString()
    }

    /**
     * @param imageUrl an address returned by [resolve].
     * @param timeoutMillis the time for the whole download, redirects included.
     * @return the image scaled to at most [MAX_SIZE_PX], null if it could not be loaded.
     */
    suspend fun load(
        imageUrl: String,
        serverUrl: String,
        authToken: String,
        client: OkHttpClient = httpClient(serverUrl, authToken),
        timeoutMillis: Long = TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS)
    ): Bitmap? = try {
        loadBytes(imageUrl, serverUrl, client, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis), MAX_BYTES)
            ?.let(::decode)
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    /**
     * Loads a pdf of the server, e.g. to show a preview of its first page. The bytes are not parsed here, a pdf is
     * uploaded by another user and must only be opened where a malformed file can do no harm.
     * @param pdfUrl an address returned by [resolve].
     * @param timeoutMillis the time for the whole download, redirects included.
     * @return the bytes of the file, at most [MAX_PDF_BYTES], null if it could not be loaded or does not start like a
     * pdf.
     */
    suspend fun loadPdfBytes(
        pdfUrl: String,
        serverUrl: String,
        authToken: String,
        client: OkHttpClient = httpClient(serverUrl, authToken),
        timeoutMillis: Long = TimeUnit.SECONDS.toMillis(TIMEOUT_SECONDS)
    ): ByteArray? = try {
        loadBytes(pdfUrl, serverUrl, client, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMillis), MAX_PDF_BYTES)
            ?.takeIf(::startsLikePdf)
    } catch (e: CancellationException) {
        throw e
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun startsLikePdf(bytes: ByteArray): Boolean =
        bytes.size >= PDF_MAGIC.size && PDF_MAGIC.indices.all { index -> bytes[index] == PDF_MAGIC[index] }

    private fun httpClient(serverUrl: String, authToken: String): OkHttpClient = mediaHttpClient(serverUrl, authToken)
        .newBuilder()
        // Redirects are followed below, only as long as they stay on the server.
        .followRedirects(false)
        .followSslRedirects(false)
        .callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /**
     * Every address, the first one and every redirect, must be a file of the server, see [resolve], before it is
     * requested.
     */
    private suspend fun loadBytes(
        fileUrl: String,
        serverUrl: String,
        client: OkHttpClient,
        deadlineNanos: Long,
        maxBytes: Long
    ): ByteArray? {
        var url = fileUrl
        repeat(MAX_REDIRECTS + 1) {
            url = resolve(url, serverUrl) ?: return null
            // Every request gets only the time that is left, so that redirects do not add up their timeouts.
            val remainingNanos = deadlineNanos - System.nanoTime()
            if (remainingNanos <= 0L) return null
            val request = Request.Builder().url(url).get().build()
            val timedClient = client.newBuilder().callTimeout(remainingNanos, TimeUnit.NANOSECONDS).build()
            val result = withMediaResponse(timedClient, request) { response ->
                if (response.isRedirect) {
                    val location = response.header("Location") ?: return@withMediaResponse Redirect(null)
                    val next = response.request.url.resolve(location)?.toString()
                    return@withMediaResponse Redirect(next)
                }
                if (!response.isSuccessful) return@withMediaResponse Body(null)
                val body = response.body ?: return@withMediaResponse Body(null)
                if (body.contentLength() > maxBytes) return@withMediaResponse Body(null)
                // The length is not always known in advance, the read stops once the limit is passed.
                val buffer = Buffer()
                val source = body.source()
                while (source.read(buffer, 8192) != -1L) {
                    if (buffer.size > maxBytes) return@withMediaResponse Body(null)
                }
                Body(buffer.readByteArray())
            }
            when (result) {
                is Body -> return result.bytes
                is Redirect -> url = result.url ?: return null
            }
        }
        return null
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sampleSize * 2) >= MAX_SIZE_PX) sampleSize *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        return scaleDown(bitmap).upright(orientationOf(bytes))
    }

    private fun scaleDown(bitmap: Bitmap): Bitmap {
        val longestSide = maxOf(bitmap.width, bitmap.height)
        if (longestSide <= MAX_SIZE_PX) return bitmap
        val factor = MAX_SIZE_PX.toFloat() / longestSide
        return bitmap.scale((bitmap.width * factor).toInt().coerceAtLeast(1), (bitmap.height * factor).toInt().coerceAtLeast(1))
    }

    private fun orientationOf(bytes: ByteArray): Int = try {
        ExifInterface(bytes.inputStream())
            .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } catch (_: IOException) {
        ExifInterface.ORIENTATION_NORMAL
    }

    /**
     * Cameras store how the device was held in the metadata, which decoding ignores.
     */
    private fun Bitmap.upright(orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(-90f)
                matrix.postScale(-1f, 1f)
            }

            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            else -> return this
        }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true)
    }

    private sealed interface Result

    private class Redirect(val url: String?) : Result

    private class Body(val bytes: ByteArray?) : Result
}
