package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl

import android.content.Context
import coil.ImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.ImageRequest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.AuthCookieUtil
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.BaseImageProvider
import okhttp3.OkHttpClient

class BaseImageProviderImpl : BaseImageProvider {

    override fun createCoil3ImageLoader(
        context: Context,
        authorizationToken: String?,
        serverUrl: String,
    ): coil3.ImageLoader {
        val okHttp = buildOkHttp(authorizationToken, serverUrl)
        return coil3.ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { okHttp }))
            }
            .build()
    }

    override fun createCoil2ImageLoader(
        context: Context,
        authorizationToken: String?,
        serverUrl: String,
    ): ImageLoader {
        return ImageLoader.Builder(context)
            .okHttpClient { buildOkHttp(authorizationToken, serverUrl) }
            .build()
    }

    override fun createImageRequest(
        context: Context,
        imageUrl: String,
    ): ImageRequest = ImageRequest.Builder(context)
        .data(imageUrl)
        .build()

    /**
     * Builds the OkHttp client used by the Coil loaders. The only
     * header-mutating network interceptor on this client is
     * [AuthCookieUtil.authCookieInterceptor]; combined with
     * `followRedirects(false)` this makes cross-host redirects fail
     * closed and strips any pre-existing credentials from every outgoing
     * request before our policy may re-add the JWT for same-origin hops.
     */
    private fun buildOkHttp(
        authorizationToken: String?,
        serverUrl: String,
    ): OkHttpClient = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .addNetworkInterceptor(
            AuthCookieUtil.authCookieInterceptor(authorizationToken, serverUrl)
        )
        .build()
}
