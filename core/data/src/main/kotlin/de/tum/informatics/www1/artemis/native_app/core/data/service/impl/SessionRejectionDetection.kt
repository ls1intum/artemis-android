package de.tum.informatics.www1.artemis.native_app.core.data.service.impl

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.data.jwtFromCookieHeader
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRejectedListener
import io.ktor.client.call.HttpClientCall
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException

private const val TAG = "SessionRejectionDetection"

/**
 * Endpoints where a 401 never means that the session ended: bad credentials, a refused SAML or passkey
 * login, or the logout itself. Not all of "api/core/public": `account` there is called with the token and
 * is how a dead session shows up in the settings.
 */
private val authenticationPaths = listOf(
    "/api/core/public/authenticate",
    "/api/core/public/saml2",
    "/api/core/public/exchange-code",
    "/api/core/public/login-options",
    "/api/core/public/register",
    "/api/core/public/logout",
    "/webauthn/",
    "/login/webauthn",
)

internal class SessionRejectionDetectionConfig {
    lateinit var listener: Lazy<SessionRejectedListener>
}

/**
 * Reports a 401 on a request that carried our token to the [SessionRejectedListener].
 *
 * A 401 only counts if
 * - the request carried a `jwt` cookie, so unauthenticated requests (login, register) never match,
 * - the response has no `WWW-Authenticate` header. Artemis answers 401 with an empty body and no such header,
 *   while a proxy or gateway that wants credentials has to send one (RFC 9110), and
 * - the request did not go to an authentication endpoint.
 *
 * Whether the request went to the configured Artemis server is left to the listener.
 */
internal val SessionRejectionDetection = createClientPlugin(
    "SessionRejectionDetection",
    ::SessionRejectionDetectionConfig
) {
    val listener = pluginConfig.listener

    on(Send) { request ->
        val call = proceed(request)
        val rejectedToken = call.rejectedToken()
        if (rejectedToken != null) {
            try {
                listener.value.onSessionRejected(call.request.url, rejectedToken)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Whatever is wrong with the listener must not hide the response of the actual request.
                Log.e(TAG, "Could not handle the rejected session", e)
            }
        }
        call
    }
}

internal fun HttpClientCall.rejectedToken(): String? {
    if (response.status != HttpStatusCode.Unauthorized) return null
    if (response.headers.contains(HttpHeaders.WWWAuthenticate)) return null

    val path = request.url.encodedPath
    if (authenticationPaths.any { path.contains(it) }) return null

    return jwtFromCookieHeader(request.headers[HttpHeaders.Cookie])
}
