package de.tum.informatics.www1.artemis.native_app.core.ui.remote_images

import de.tum.informatics.www1.artemis.native_app.core.ui.BuildConfig
import io.ktor.http.HttpHeaders
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor

/**
 * Single source of truth for the "attach the Artemis JWT cookie only to our
 * Artemis origin" policy that image, PDF and download paths share.
 *
 * Any request that could hit an attacker-controlled host (because the URL
 * comes from message markdown) must go through [authCookieInterceptor]
 * installed on an OkHttp client that disables redirect following. That
 * client-level setup lives next to the callers; this object owns the policy
 * decision itself.
 */
internal object AuthCookieUtil {

    /**
     * True only if [targetUrl] names the same Artemis instance we are
     * authenticated against.
     *
     * Policy:
     * - Non-blank [authToken] (null / "" / whitespace all fail).
     * - Target must be reachable through an [HttpUrl] (so http(s) only;
     *   file:, data:, javascript: and the like fail).
     * - Scheme must be https. HTTP is accepted only on well-known loopback
     *   hosts and only in debug builds, so release builds never put the
     *   JWT on the wire unencrypted.
     * - Canonical host (lowercased, IDN -> punycode) must match exactly.
     *   Sub- and super-domains fail.
     * - Effective port must match (default-port omission is normalised by
     *   [HttpUrl]).
     *
     * Fail-closed on any parse error.
     */
    fun shouldAttachAuthCookie(
        targetUrl: String,
        serverUrl: String,
        authToken: String?,
    ): Boolean {
        if (authToken.isNullOrBlank()) return false
        if (targetUrl.isBlank() || serverUrl.isBlank()) return false
        val target = targetUrl.toHttpUrlOrNull() ?: return false
        val server = serverUrl.toHttpUrlOrNull() ?: return false
        if (!schemeAllowed(target) || !schemeAllowed(server)) return false
        return sameOrigin(target, server)
    }

    private fun schemeAllowed(u: HttpUrl): Boolean =
        u.scheme == "https" || (isDebugBuild() && isLoopback(u.host))

    /**
     * Debug builds only: the loopback allow-list is the emulator-to-host
     * boundary, not a cryptographic one, so release builds must stay on
     * https even for localhost.
     */
    private fun isDebugBuild(): Boolean = BuildConfig.DEBUG

    private fun isLoopback(host: String): Boolean =
        host == "localhost" ||
            host == "127.0.0.1" ||
            host == "::1" ||
            host == "10.0.2.2"

    private fun sameOrigin(a: HttpUrl, b: HttpUrl): Boolean {
        if (a.scheme != b.scheme) return false
        if (a.host != b.host) return false
        return a.port == b.port
    }

    /**
     * Shared OkHttp network interceptor enforcing the policy per hop.
     *
     * On every request the interceptor:
     * 1. Strips any pre-existing `Cookie`, `Authorization` and
     *    `Proxy-Authorization` header. Nothing on these paths is supposed
     *    to add those; anything we see must come from a layer we do not
     *    fully control, and is not allowed to reach a foreign host.
     * 2. If, and only if, [shouldAttachAuthCookie] is true for the hop
     *    URL, re-adds `Cookie: jwt=$authToken`.
     * 3. Proceeds.
     *
     * The OkHttp clients hosting this interceptor also set
     * `followRedirects(false)` and `followSslRedirects(false)` so a
     * same-origin 3xx can never silently become a foreign-origin hop.
     *
     * This must be the only header-mutating network interceptor on each
     * client, so no later interceptor can re-add credentials.
     */
    fun authCookieInterceptor(
        authorizationToken: String?,
        serverUrl: String,
    ): Interceptor = Interceptor { chain ->
        val stripped = chain.request().newBuilder()
            .removeHeader(HttpHeaders.Cookie)
            .removeHeader(HttpHeaders.Authorization)
            .removeHeader(PROXY_AUTHORIZATION)
            .build()
        val outgoing = if (
            shouldAttachAuthCookie(
                targetUrl = stripped.url.toString(),
                serverUrl = serverUrl,
                authToken = authorizationToken,
            )
        ) {
            stripped.newBuilder()
                .addHeader(HttpHeaders.Cookie, "jwt=$authorizationToken")
                .build()
        } else {
            stripped
        }
        chain.proceed(outgoing)
    }

    private const val PROXY_AUTHORIZATION = "Proxy-Authorization"
}
