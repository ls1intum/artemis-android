package de.tum.informatics.www1.artemis.native_app.core.ui.compose

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.Image as CoilImage
import coil3.compose.AsyncImagePainter
import coil3.toBitmap
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.util.detectTransformGesturesIfZoomed
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.ImageFile
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources.ImageShareFiles
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.rememberShareWithNotice
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val TEST_TAG_IMAGE_VIEW_MENU = "image_view_menu"

@Composable
fun ArtemisImageView(
    modifier: Modifier = Modifier,
    imageFile: ImageFile,
    shareNotice: ShareNotice,
    dismiss: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var showMenu by remember { mutableStateOf(false) }
    var isSharing by remember { mutableStateOf(false) }
    val shareWithNotice = rememberShareWithNotice(imageFile.url)

    val artemisImageProvider = LocalArtemisImageProvider.current
    val painter = artemisImageProvider.rememberArtemisAsyncImagePainterByUrl(imageUrl = imageFile.url)
    val painterState by painter.state.collectAsState()

    val gestureModifier = Modifier.pointerInput(Unit) {
        detectTransformGesturesIfZoomed(scale = { scale }) { _, pan, zoom, _ ->
            val newScale = (scale * zoom).coerceIn(1f, 5f)
            scale = newScale
            if (scale > 1f) {
                offset += pan
            } else {
                offset = Offset.Zero
            }
        }
    }

    Column(
        modifier = modifier
            .padding(Spacings.BottomSheetContentPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = imageFile.filename,
            style = MaterialTheme.typography.titleMedium
        )

        Box(
            modifier = modifier
                .fillMaxSize()
                .clipToBounds()
                .clip(MaterialTheme.shapes.medium)
                .background(MaterialTheme.colorScheme.surfaceContainer)
        ) {
            when (painterState) {
                is AsyncImagePainter.State.Success -> {
                    Image(
                        painter = painter,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y,
                            )
                            .then(gestureModifier)
                    )
                }

                is AsyncImagePainter.State.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }

                is AsyncImagePainter.State.Error -> {
                    Toast.makeText(
                        LocalContext.current,
                        stringResource(id = R.string.image_view_error_loading),
                        Toast.LENGTH_LONG
                    ).show()

                    dismiss()
                }

                AsyncImagePainter.State.Empty -> {} // required by compiler and needs to be empty
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
            ) {
                if (showMenu) {
                    Spacer(modifier = Modifier.height(16.dp))
                }

                FloatingActionButton(
                    onClick = { showMenu = !showMenu },
                    modifier = Modifier.testTag(TEST_TAG_IMAGE_VIEW_MENU)
                ) {
                    Icon(imageVector = Icons.Default.MoreHoriz, contentDescription = null)
                }

                ImageActionDropDownMenu(
                    modifier = Modifier,
                    isExpanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    downloadImage = {
                        showMenu = false
                        imageFile.download(context)
                    },
                    shareImage = {
                        showMenu = false
                        val loadedImage = (painterState as? AsyncImagePainter.State.Success)?.result?.image
                        if (loadedImage != null && !isSharing) {
                            shareWithNotice(shareNotice) {
                                isSharing = true
                                coroutineScope.launch {
                                    try {
                                        writeAndShareImage(context, imageFile, loadedImage)
                                    } finally {
                                        isSharing = false
                                    }
                                }
                            }
                        }
                    },
                    isShareEnabled = painterState is AsyncImagePainter.State.Success && !isSharing
                )
            }
        }
    }
}

@Composable
private fun ImageActionDropDownMenu(
    modifier: Modifier,
    isExpanded: Boolean,
    onDismissRequest: () -> Unit,
    downloadImage: () -> Unit,
    shareImage: () -> Unit,
    isShareEnabled: Boolean,
) {
    DropdownMenu(
        modifier = modifier,
        expanded = isExpanded,
        onDismissRequest = onDismissRequest
    ) {
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Download,
                    contentDescription = null
                )
            },
            text = { Text(stringResource(R.string.image_view_download_menu_item)) },
            onClick = downloadImage
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = null
                )
            },
            text = { Text(stringResource(R.string.image_view_share_menu_item)) },
            onClick = shareImage,
            enabled = isShareEnabled
        )
    }
}

/**
 * Writes the loaded image to its own file in the cache directory, which the app's file provider exposes, and opens the
 * share sheet with it.
 */
private suspend fun writeAndShareImage(context: Context, imageFile: ImageFile, image: CoilImage) {
    val file = try {
        withContext(Dispatchers.IO) {
            ImageShareFiles.write(context.cacheDir, imageFile.filename, image.toBitmap())
        }
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Toast.makeText(context, R.string.image_view_share_error, Toast.LENGTH_LONG).show()
        return
    }

    imageFile.share(context, file)
}
