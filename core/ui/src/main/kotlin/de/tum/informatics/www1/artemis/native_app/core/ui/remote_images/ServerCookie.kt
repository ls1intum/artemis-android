package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import io.ktor.http.HttpHeaders
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Returns the Cookie header value for a request to [url], or null if the request does not target
 * the configured server ([serverUrl]) or no [authToken] is available.
 */
internal fun serverCookieHeader(url: String, serverUrl: String, authToken: String): String? {
    if (authToken.isBlank()) return null
    val target = url.toHttpUrlOrNull() ?: return null
    val server = serverUrl.toHttpUrlOrNull() ?: return null
    return if (isSameOrigin(target, server)) "jwt=$authToken" else null
}

/**
 * Returns the canonical form of [url] if it points to the file endpoint of the configured server,
 * otherwise null. DownloadManager follows redirects itself and sends added headers on every hop, so
 * downloads only carry the cookie for this endpoint, which serves files directly.
 */
internal fun serverFileUrl(url: String, serverUrl: String): HttpUrl? {
    val target = url.toHttpUrlOrNull() ?: return null
    val server = serverUrl.toHttpUrlOrNull() ?: return null
    val filesPath = server.newBuilder()
        .apply { Api.Core.Files.path.forEach { addPathSegment(it) } }
        .build()
        .encodedPath
    val isFile = isSameOrigin(target, server) && target.encodedPath.startsWith("$filesPath/")
    return if (isFile) target else null
}

private fun isSameOrigin(url: HttpUrl, other: HttpUrl): Boolean =
    url.scheme == other.scheme && url.host == other.host && url.port == other.port

/**
 * Network interceptor that removes the Cookie header from every request (including redirect
 * follow-ups) whose origin differs from the origin of the call's initial request.
 */
object CrossOriginCookieInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.header(HttpHeaders.Cookie) == null || isSameOrigin(request.url, chain.call().request().url)) {
            return chain.proceed(request)
        }
        return chain.proceed(request.newBuilder().removeHeader(HttpHeaders.Cookie).build())
    }
}
