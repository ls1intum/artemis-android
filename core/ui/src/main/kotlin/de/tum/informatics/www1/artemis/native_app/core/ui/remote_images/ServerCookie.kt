package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.ui.media.normalizedMediaOrigin
import de.tum.informatics.www1.artemis.native_app.core.ui.media.sameMediaOrigin
import io.ktor.http.HttpHeaders
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

/**
 * Returns the Cookie header value for a request starting at [url], or null if the request does not
 * target the configured server ([serverUrl]) or no [authToken] is available.
 *
 * The origin comparison is [sameMediaOrigin] (java.net.URI based, rejects user-info and non-ASCII
 * hosts). OkHttp parses URLs differently from java.net.URI, so the URL OkHttp will actually request
 * has to be on the server origin as well; anything the two parsers disagree on gets no cookie.
 */
internal fun serverCookieHeader(url: String, serverUrl: String, authToken: String): String? {
    if (authToken.isBlank()) return null
    val requested = url.toHttpUrlOrNull()?.toString() ?: return null
    val onServer = sameMediaOrigin(serverUrl, url) && sameMediaOrigin(serverUrl, requested)
    return if (onServer) "jwt=$authToken" else null
}

/**
 * Returns the canonical form of [url] if it points to the file endpoint of the configured server,
 * otherwise null. DownloadManager follows redirects itself and sends added headers on every hop, so
 * downloads only carry the cookie for this endpoint, which serves files directly.
 */
internal fun serverFileUrl(url: String, serverUrl: String): HttpUrl? {
    val target = url.toHttpUrlOrNull() ?: return null
    val server = serverUrl.toHttpUrlOrNull() ?: return null
    if (!sameMediaOrigin(serverUrl, url) || !sameMediaOrigin(serverUrl, target.toString())) return null
    val filesPath = server.newBuilder()
        .apply { Api.Core.Files.path.forEach { addPathSegment(it) } }
        .build()
        .encodedPath
    return target.takeIf { it.encodedPath.startsWith("$filesPath/") }
}

/** Per call state: shared by all hops of one call, because redirect follow-ups keep the tags. */
private class CookieOriginScope(val initialOrigin: String?) {
    @Volatile
    var leftInitialOrigin = false
}

/**
 * Makes sure a Cookie header set on the initial request (see [serverCookieHeader]) only reaches the
 * origin the call started on. The policy is sticky like the one of `mediaHttpClient`: once any hop
 * of the call (redirect) leaves that origin, no later hop gets the cookie again, not even when it
 * returns to the original origin. Everything that cannot be classified fails closed.
 */
fun OkHttpClient.Builder.restrictCookieToInitialOrigin(): OkHttpClient.Builder =
    addInterceptor { chain ->
        val request = chain.request().newBuilder()
            .tag(
                CookieOriginScope::class.java,
                CookieOriginScope(normalizedMediaOrigin(chain.request().url.toString()))
            )
            .build()
        chain.proceed(request)
    }.addNetworkInterceptor { chain ->
        val request = chain.request()
        val scope = request.tag(CookieOriginScope::class.java)
        val origin = normalizedMediaOrigin(request.url.toString())
        if (scope != null && (origin == null || origin != scope.initialOrigin)) {
            scope.leftInitialOrigin = true
        }
        if (scope == null || scope.leftInitialOrigin) {
            chain.proceed(request.newBuilder().removeHeader(HttpHeaders.Cookie).build())
        } else {
            chain.proceed(request)
        }
    }
