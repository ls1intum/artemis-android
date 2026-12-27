package de.tum.informatics.www1.artemis.native_app.core.ui.compose

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.SemanticsPropertyReceiver
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImagePainter
import coil3.toBitmap
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.ImageFile
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.ImageShareFiles
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.rememberShareWithNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI

const val TEST_TAG_IMAGE_VIEWER_IMAGE = "image_viewer_image"
const val TEST_TAG_IMAGE_VIEWER_CLOSE = "image_viewer_close"
const val TEST_TAG_IMAGE_VIEWER_SHARE = "image_viewer_share"

private const val MAX_ZOOM_SCALE = 5f
private const val DOUBLE_TAP_ZOOM_SCALE = 2.5f

internal val ImageZoomScaleKey = SemanticsPropertyKey<Float>("ImageZoomScale")
private var SemanticsPropertyReceiver.imageZoomScale by ImageZoomScaleKey

/**
 * Zoom and pan of the image viewer. The image is fitted into the container, scaled around the container's centre
 * and then moved by [offset], which never lets an edge of the zoomed image move past the container's edge.
 * [imageSize] is the image's own size, used to compute the fitted size; when it is unknown, the image is assumed
 * to fill the container.
 */
internal class ImageZoomState {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    /**
     * Applies a pinch or pan gesture: zooms by [zoom] around [centroid] and then moves by [pan].
     */
    fun onTransform(centroid: Offset, pan: Offset, zoom: Float, containerSize: Size, imageSize: Size) {
        val newScale = (scale * zoom).coerceIn(1f, MAX_ZOOM_SCALE)
        val zoomedOffset = offsetKeepingPointFixed(centroid, newScale, containerSize)
        update(newScale, zoomedOffset + pan, containerSize, imageSize)
    }

    /**
     * Zooms in at [position], or back to the whole image if it is already zoomed in.
     */
    fun onDoubleTap(position: Offset, containerSize: Size, imageSize: Size) {
        if (scale > 1f) {
            update(1f, Offset.Zero, containerSize, imageSize)
        } else {
            val zoomedOffset = offsetKeepingPointFixed(position, DOUBLE_TAP_ZOOM_SCALE, containerSize)
            update(DOUBLE_TAP_ZOOM_SCALE, zoomedOffset, containerSize, imageSize)
        }
    }

    /**
     * Keeps the current zoom within the new bounds after the container or the image changed its size, for example
     * after a rotation.
     */
    fun onSizeChanged(containerSize: Size, imageSize: Size) {
        update(scale, offset, containerSize, imageSize)
    }

    // Keeps the image point under [point] in place while the scale changes to [newScale].
    private fun offsetKeepingPointFixed(point: Offset, newScale: Float, containerSize: Size): Offset {
        val fromCenter = point - containerSize.center()
        return fromCenter - (fromCenter - offset) * (newScale / scale)
    }

    private fun update(newScale: Float, newOffset: Offset, containerSize: Size, imageSize: Size) {
        val fittedSize = fittedSize(containerSize, imageSize)
        val maxX = ((fittedSize.width * newScale - containerSize.width) / 2f).coerceAtLeast(0f)
        val maxY = ((fittedSize.height * newScale - containerSize.height) / 2f).coerceAtLeast(0f)
        scale = newScale
        offset = Offset(
            x = newOffset.x.coerceIn(-maxX, maxX),
            y = newOffset.y.coerceIn(-maxY, maxY)
        )
    }

    // The size of the image when it is fitted into the container (ContentScale.Fit).
    private fun fittedSize(containerSize: Size, imageSize: Size): Size {
        if (imageSize.isUnspecified || imageSize.width <= 0f || imageSize.height <= 0f) return containerSize
        val fitScale = minOf(containerSize.width / imageSize.width, containerSize.height / imageSize.height)
        return Size(imageSize.width * fitScale, imageSize.height * fitScale)
    }

    private fun Size.center(): Offset = Offset(width / 2f, height / 2f)
}

/**
 * Shows the image at [url] in full screen: pinch to zoom, drag to pan when zoomed, double tap to zoom in or out,
 * a close and a share button, as on iOS. The image is loaded with the Artemis image provider, so images on the
 * Artemis server are requested with the user's authentication.
 *
 * @param shareNotice what the user has to confirm before the image is shared.
 */
@Composable
fun ImageViewerDialog(
    url: String,
    description: String?,
    shareNotice: ShareNotice,
    onDismissRequest: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        ImageViewerContent(
            url = url,
            description = description,
            shareNotice = shareNotice,
            onDismissRequest = onDismissRequest
        )
    }
}

@Composable
private fun ImageViewerContent(
    url: String,
    description: String?,
    shareNotice: ShareNotice,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val zoomState = remember { ImageZoomState() }
    var containerSize by remember { mutableStateOf(Size.Zero) }
    var isSharing by remember { mutableStateOf(false) }
    val shareWithNotice = rememberShareWithNotice(key = url)
    val zoomInLabel = stringResource(id = R.string.image_view_zoom_in)
    val zoomOutLabel = stringResource(id = R.string.image_view_zoom_out)

    val painter = LocalArtemisImageProvider.current.rememberArtemisAsyncImagePainterByUrl(imageUrl = url)
    val painterState by painter.state.collectAsState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when (val state = painterState) {
            is AsyncImagePainter.State.Success -> {
                val imageSize = painter.intrinsicSize
                Image(
                    painter = painter,
                    contentDescription = description,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .onSizeChanged { size ->
                            containerSize = size.toSize()
                            zoomState.onSizeChanged(containerSize, imageSize)
                        }
                        .testTag(TEST_TAG_IMAGE_VIEWER_IMAGE)
                        .semantics {
                            imageZoomScale = zoomState.scale
                            // Gives screen reader users the double tap zoom, which is otherwise a gesture only.
                            customActions = listOf(
                                CustomAccessibilityAction(if (zoomState.scale > 1f) zoomOutLabel else zoomInLabel) {
                                    zoomState.onDoubleTap(containerSize.center, containerSize, imageSize)
                                    true
                                }
                            )
                        }
                        .pointerInput(imageSize) {
                            detectTapGestures(
                                onDoubleTap = { position ->
                                    zoomState.onDoubleTap(position, size.toSize(), imageSize)
                                }
                            )
                        }
                        .pointerInput(imageSize) {
                            detectTransformGestures { centroid, pan, zoom, _ ->
                                zoomState.onTransform(centroid, pan, zoom, size.toSize(), imageSize)
                            }
                        }
                        .graphicsLayer(
                            scaleX = zoomState.scale,
                            scaleY = zoomState.scale,
                            translationX = zoomState.offset.x,
                            translationY = zoomState.offset.y,
                        )
                )
            }

            is AsyncImagePainter.State.Error -> {
                Text(
                    text = stringResource(id = R.string.image_view_error_loading),
                    color = Color.White,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(16.dp)
                )
            }

            is AsyncImagePainter.State.Loading, AsyncImagePainter.State.Empty -> {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center),
                    color = Color.White
                )
            }
        }

        val loadedImage = (painterState as? AsyncImagePainter.State.Success)?.result?.image

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                modifier = Modifier.testTag(TEST_TAG_IMAGE_VIEWER_CLOSE),
                onClick = onDismissRequest,
                colors = IconButtonDefaults.iconButtonColors(contentColor = Color.White)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(id = R.string.image_view_close)
                )
            }

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                modifier = Modifier.testTag(TEST_TAG_IMAGE_VIEWER_SHARE),
                enabled = loadedImage != null && !isSharing,
                onClick = {
                    val image = loadedImage ?: return@IconButton
                    if (isSharing) return@IconButton
                    shareWithNotice(shareNotice) {
                        isSharing = true
                        coroutineScope.launch {
                            try {
                                shareImage(context, url, image.toBitmap())
                            } finally {
                                isSharing = false
                            }
                        }
                    }
                },
                colors = IconButtonDefaults.iconButtonColors(
                    contentColor = Color.White,
                    disabledContentColor = Color.White.copy(alpha = 0.38f)
                )
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = stringResource(id = R.string.image_view_share_menu_item)
                )
            }
        }
    }
}

/**
 * Writes the loaded image to the cache directory, which the app's file provider exposes, and opens the share sheet.
 */
private suspend fun shareImage(context: Context, url: String, bitmap: Bitmap) {
    val file = try {
        withContext(Dispatchers.IO) {
            ImageShareFiles.write(context.cacheDir, imageShareFileName(url), bitmap)
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Toast.makeText(context, R.string.image_view_share_error, Toast.LENGTH_LONG).show()
        return
    }

    ImageFile(url = url, authToken = "", filename = file.name, serverUrl = "").share(context, file)
}

/**
 * The name of the shared file: the image's file name with a png extension, as the image is shared as png.
 */
internal fun imageShareFileName(url: String): String {
    val lastSegment = runCatching { URI(url.replace(" ", "%20")).path }.getOrNull()
        ?.substringAfterLast('/')
        .orEmpty()
    val baseName = lastSegment.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9._-]"), "_")
    return "${baseName.ifBlank { "image" }}.png"
}
