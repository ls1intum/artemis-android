package de.tum.informatics.www1.artemis.native_app.core.ui.markdown

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.decode.DataSource
import coil.intercept.Interceptor
import coil.request.SuccessResult
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.ImageResult
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider

/**
 * Loads every Markdown image (Coil 2, used by Markwon) as a 400 x 200 bitmap without network access and records the
 * urls the image viewer requests (Coil 3). Use together with `ArtemisImageProviderStub.setup`, which makes Coil 3
 * return a fake image.
 */
internal class RecordingImageProvider : ArtemisImageProvider {

    val viewerRequestedUrls = mutableListOf<String>()

    override suspend fun loadArtemisImage(context: Context, imagePath: String): ImageResult =
        ErrorResult(
            image = null,
            request = ImageRequest.Builder(context).data(imagePath).build(),
            throwable = IllegalStateException("Not used in this test")
        )

    @Composable
    override fun rememberArtemisImageRequest(imagePath: String): ImageRequest =
        rememberArtemisImageRequestByUrl(imagePath)

    @Composable
    override fun rememberArtemisImageRequestByUrl(imageUrl: String): ImageRequest {
        val context = LocalContext.current
        SideEffect { viewerRequestedUrls += imageUrl }
        return remember(imageUrl) { ImageRequest.Builder(context).data(imageUrl).build() }
    }

    @Composable
    override fun rememberArtemisImageLoader(): coil.ImageLoader {
        val context = LocalContext.current
        return remember {
            coil.ImageLoader.Builder(context)
                .components {
                    add(Interceptor { chain ->
                        SuccessResult(
                            drawable = BitmapDrawable(
                                context.resources,
                                Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
                            ),
                            request = chain.request,
                            dataSource = DataSource.MEMORY
                        )
                    })
                }
                .build()
        }
    }
}
