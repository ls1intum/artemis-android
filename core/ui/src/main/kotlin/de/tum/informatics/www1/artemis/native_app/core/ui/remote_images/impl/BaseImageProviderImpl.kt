package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.impl

import android.content.Context
import coil.ImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.BaseImageProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.CrossOriginCookieInterceptor
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.serverCookieHeader
import io.ktor.http.HttpHeaders

class BaseImageProviderImpl : BaseImageProvider {
    override fun createImageRequest(
        context: Context,
        imageUrl: String,
        serverUrl: String,
        authorizationToken: String?,
    ): ImageRequest {
        val builder = ImageRequest.Builder(context)
            .data(imageUrl)

        serverCookieHeader(imageUrl, serverUrl, authorizationToken.orEmpty())?.let { cookie ->
            val headers = NetworkHeaders.Builder()
                .set(HttpHeaders.Cookie, cookie)
                .build()

            builder.httpHeaders(headers)
        }

        return builder.build()
    }

    override fun createCoil2ImageLoader(
        context: Context,
        serverUrl: String,
        authorizationToken: String
    ): ImageLoader {
        return ImageLoader.Builder(context)
            .okHttpClient {
                okhttp3.OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        val cookie = serverCookieHeader(request.url.toString(), serverUrl, authorizationToken)
                            ?: return@addInterceptor chain.proceed(request)
                        chain.proceed(request.newBuilder().header(HttpHeaders.Cookie, cookie).build())
                    }
                    .addNetworkInterceptor(CrossOriginCookieInterceptor)
                    .build()
            }
            .build()
    }
}
