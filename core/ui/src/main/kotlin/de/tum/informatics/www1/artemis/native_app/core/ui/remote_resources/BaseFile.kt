package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.core.content.ContextCompat.getString
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.AuthCookieUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.net.UnknownHostException

/**
 * Base class for files that can be downloaded and shared.
 *
 * @property authToken The authentication token used for downloading the file.
 * @property filename The name of the file.
 * @property url The URL of the file.
 * @property serverUrl The origin we are authenticated against. The JWT
 *   cookie is attached only when [url]'s hop matches this origin, so the
 *   token cannot reach an attacker-controlled host.
 */
abstract class BaseFile(
    open val authToken: String,
    open val filename: String,
    open val url: String,
    open val serverUrl: String,
) {
    abstract fun share(context: Context, file: File)

    /**
     * Downloads [url] to the user's Downloads collection via [MediaStore].
     *
     * Uses our own OkHttp client with `followRedirects(false)` and the
     * shared [AuthCookieUtil.authCookieInterceptor] so the JWT cookie
     * never leaks over a cross-host redirect. Replaces the previous
     * `DownloadManager`-based implementation, which could not enforce a
     * hop-level cookie policy.
     */
    @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
    fun download(context: Context) {
        val appContext = context.applicationContext
        GlobalScope.launch(Dispatchers.IO) {
            performDownload(appContext)
        }
    }

    internal suspend fun performDownload(context: Context) {
        val okHttp = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .addNetworkInterceptor(
                AuthCookieUtil.authCookieInterceptor(authToken, serverUrl)
            )
            .build()

        val request = Request.Builder().url(url).build()

        showToast(context, R.string.file_downloading_toast, Toast.LENGTH_SHORT)

        var pendingUri: Uri? = null
        val resolver = context.contentResolver
        runCatching {
            okHttp.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("Download failed: HTTP ${response.code}")
                }
                val body = response.body ?: throw IOException("Empty response body")

                val pendingValues = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, filename)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    pendingValues,
                ) ?: throw IOException("Could not insert into MediaStore.Downloads")
                pendingUri = uri

                val out = resolver.openOutputStream(uri)
                    ?: throw IOException("MediaStore refused an output stream")
                out.use { body.byteStream().copyTo(it) }

                val completedValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(uri, completedValues, null, null)
            }
        }.onFailure { cause ->
            pendingUri?.let { runCatching { resolver.delete(it, null, null) } }
            Log.e(TAG, "File download failed", cause)
            val errorMessage = when (cause) {
                is UnknownHostException -> R.string.file_error_no_internet
                else -> R.string.file_error_downloading
            }
            showToast(context, errorMessage, Toast.LENGTH_LONG)
        }
    }

    private suspend fun showToast(context: Context, resId: Int, duration: Int) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            Toast.makeText(context, getString(context, resId), duration).show()
        } else {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, getString(context, resId), duration).show()
            }
        }
    }

    private companion object {
        const val TAG = "BaseFile"
    }
}
