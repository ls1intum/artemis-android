package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import coil.ImageLoader
import coil3.request.ImageRequest
import coil3.request.ImageResult
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.authTokenOrEmptyString
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.ArtemisImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.BaseImageProvider
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments

class ArtemisImageProviderImpl(
    private val artemisContextProvider: ArtemisContextProvider,
    private val imageProvider: BaseImageProvider
) : ArtemisImageProvider {

    private val artemisContext: ArtemisContext
        get() = artemisContextProvider.stateFlow.value

    override suspend fun loadArtemisImage(context: Context, imagePath: String): ImageResult {
        val imageUrl = URLBuilder(artemisContext.serverUrl)
            .appendPathSegments(*Api.Core.Files.path)
            .appendPathSegments(imagePath)
            .buildString()
        val request = imageProvider.createImageRequest(
            context = context,
            imageUrl = imageUrl,
        )

        val loader = imageProvider.createCoil3ImageLoader(
            context = context,
            authorizationToken = artemisContext.authTokenOrEmptyString,
            serverUrl = artemisContext.serverUrl,
        )
        return loader.execute(request)
    }

    @Composable
    override fun rememberArtemisImageRequest(imagePath: String): ImageRequest {
        val artemisContext by artemisContextProvider.collectArtemisContextAsState()

        val imageUrl = URLBuilder(artemisContext.serverUrl)
            .appendPathSegments(*Api.Core.Files.path)
            .appendPathSegments(imagePath)
            .buildString()
        val context = LocalContext.current

        return remember(imageUrl) {
            imageProvider.createImageRequest(
                context = context,
                imageUrl = imageUrl,
            )
        }
    }

    @Composable
    override fun rememberArtemisImageRequestByUrl(imageUrl: String): ImageRequest {
        val context = LocalContext.current

        return remember(imageUrl) {
            imageProvider.createImageRequest(
                context = context,
                imageUrl = imageUrl,
            )
        }
    }

    @Composable
    override fun rememberArtemisCoil3ImageLoader(): coil3.ImageLoader {
        val artemisContext by artemisContextProvider.collectArtemisContextAsState()
        val authorizationToken = artemisContext.authTokenOrEmptyString
        val serverUrl = artemisContext.serverUrl
        val context = LocalContext.current

        return remember(authorizationToken, serverUrl) {
            imageProvider.createCoil3ImageLoader(context, authorizationToken, serverUrl)
        }
    }

    @Composable
    override fun rememberArtemisImageLoader(): ImageLoader {
        val artemisContext by artemisContextProvider.collectArtemisContextAsState()
        val authorizationToken = artemisContext.authTokenOrEmptyString
        val serverUrl = artemisContext.serverUrl
        val context = LocalContext.current

        return remember(authorizationToken, serverUrl) {
            imageProvider.createCoil2ImageLoader(context, authorizationToken, serverUrl)
        }
    }
}
