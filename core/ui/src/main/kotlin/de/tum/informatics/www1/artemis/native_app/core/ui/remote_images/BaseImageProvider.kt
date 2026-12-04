package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import android.content.Context
import coil3.request.ImageRequest

/**
 * Builds the Coil loaders and image requests that the app uses to display
 * remote images. All image-URL-handling goes through the loaders so the
 * JWT-cookie policy lives in a single OkHttp network interceptor (see
 * [AuthCookieUtil.authCookieInterceptor]).
 */
interface BaseImageProvider {

    /**
     * Coil3 image loader whose OkHttp client enforces the cookie policy
     * and refuses to follow cross-host redirects.
     */
    fun createCoil3ImageLoader(
        context: Context,
        authorizationToken: String?,
        serverUrl: String,
    ): coil3.ImageLoader

    /**
     * Coil2 image loader with the same policy and redirect settings.
     * Markwon uses this.
     */
    fun createCoil2ImageLoader(
        context: Context,
        authorizationToken: String?,
        serverUrl: String,
    ): coil.ImageLoader

    /**
     * Plain Coil3 [ImageRequest] for [imageUrl]. The policy is applied by
     * the loader at request time; this helper exists so callers can pair
     * the request with a matching loader through `rememberAsyncImagePainter`.
     */
    fun createImageRequest(
        context: Context,
        imageUrl: String,
    ): ImageRequest
}
