package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.MimeTypeMap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.PdfFile
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.VerticalPdfView
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.pdf.render.state.VerticalPdfReaderState
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun AssessedFile(submission: ReviewSubmission?, service: ResultReviewService, session: ArtemisContext.LoggedIn, onDenied: () -> Unit) {
    val context = LocalContext.current
    val url = remember(submission, session.serverUrl) { reviewFileUrl(session.serverUrl, submission?.filePath) }
    if (url == null) { Text(stringResource(R.string.review_file_unavailable)); return }
    val filename = remember(url) { android.net.Uri.parse(url).lastPathSegment ?: "submission" }
    val extension = filename.substringAfterLast('.', "").lowercase()
    var requested by remember(url) { mutableStateOf(false) }
    var retry by remember(url) { mutableIntStateOf(0) }
    var loading by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    var downloaded by remember(url) { mutableStateOf<File?>(null) }
    DisposableEffect(url) { onDispose { downloaded?.delete() } }
    LaunchedEffect(url, requested, retry) {
        if (requested) {
            loading = true
            try {
                val bytes = service.file(session, url)
                val file = withContext(Dispatchers.IO) {
                    File.createTempFile("assessed-${submission?.id}-", ".$extension", context.cacheDir).apply { writeBytes(bytes) }
                }
                downloaded?.delete()
                downloaded = file
                failed = false
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { failed = true; if (isReviewAccessDenied(error)) onDenied() }
            finally { loading = false }
        }
    }
    Text(filename, style = MaterialTheme.typography.titleSmall)
    val file = downloaded
    if (file == null) {
        if (failed) Text(stringResource(R.string.review_file_error))
        OutlinedButton(enabled = !loading, onClick = { requested = true; retry++ }) {
            Text(stringResource(if (loading) R.string.review_loading else if (failed) R.string.review_retry else R.string.review_open_file))
        }
    } else when (extension) {
        "pdf" -> {
            // Reuse the zoomable native reader, with an already authenticated, transient local artifact.
            // Its state is not saved: neither credentials nor protected work enter a saved-state bundle.
            val pdf = remember(file) { PdfFile("", "", filename, serverUrl = "", documentScopeKey = "review:${file.name}", localFile = file) }
            val state = remember(file) { VerticalPdfReaderState(pdf, isZoomEnabled = true) }
            if (state.error != null) Text(stringResource(R.string.review_file_error))
            else {
                if (state.pdfPageCount > 0) Text(stringResource(R.string.review_pdf_pages, state.firstVisiblePage, state.pdfPageCount), style = MaterialTheme.typography.labelMedium)
                VerticalPdfView(state, Modifier.fillMaxWidth().height(540.dp))
            }
        }
        "png", "jpg", "jpeg", "webp", "gif" -> {
            // Decoded off the main thread and downsampled, so huge photos can neither freeze nor crash the screen.
            val decoded by produceState<DecodedReviewImage?>(null, file) {
                value = withContext(Dispatchers.IO) { DecodedReviewImage(decodeBoundedBitmap(file.path)?.asImageBitmap()) }
            }
            val loadedImage = decoded
            if (loadedImage == null) CircularProgressIndicator()
            else if (loadedImage.bitmap != null) Image(loadedImage.bitmap, contentDescription = filename, modifier = Modifier.fillMaxWidth())
            else Text(stringResource(R.string.review_file_error))
        }
        else -> OutlinedButton(onClick = {
            runCatching {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "application/octet-stream").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
            }.onFailure { failed = true }
        }) { Text(stringResource(R.string.review_open_file)) }
    }
    if (failed && file != null) Text(stringResource(R.string.review_file_error))
}

private class DecodedReviewImage(val bitmap: ImageBitmap?)

/** Longest edge of an assessed image held in memory; larger photos are downsampled when decoded. */
internal const val REVIEW_IMAGE_MAX_EDGE = 2048

/** Power-of-two `inSampleSize` that brings the longest edge down to at most [maxEdge]. */
internal fun reviewImageSampleSize(width: Int, height: Int, maxEdge: Int = REVIEW_IMAGE_MAX_EDGE): Int {
    if (width <= 0 || height <= 0) return 1
    var sampleSize = 1
    while (maxOf(width, height) / sampleSize > maxEdge) sampleSize *= 2
    return sampleSize
}

/** Reads the bounds first and then decodes a downsampled bitmap. Returns null if the file is not a decodable image. */
internal fun decodeBoundedBitmap(path: String, maxEdge: Int = REVIEW_IMAGE_MAX_EDGE): Bitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
    else BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = reviewImageSampleSize(bounds.outWidth, bounds.outHeight, maxEdge) })
} catch (_: OutOfMemoryError) { null }
