package de.tum.informatics.www1.artemis.native_app.core.data.service.impl

import android.util.Log
import de.tum.informatics.www1.artemis.native_app.core.data.jwtFromCookieHeader
import de.tum.informatics.www1.artemis.native_app.core.data.service.SessionRenewedListener
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.http.HttpHeaders
import io.ktor.http.setCookie
import kotlinx.coroutines.CancellationException

private const val TAG = "SessionRenewalDetection"

internal class SessionRenewalDetectionConfig {
    lateinit var listener: Lazy<SessionRenewedListener>
}

/**
 * Reports a new token to the [SessionRenewedListener].
 *
 * The server extends a session in use: once less than half of the token's lifetime is left, the response to any request
 * that carried the token sets a new `jwt` cookie. This client stores no cookies, so nobody else would notice it.
 *
 * Whether the request went to the configured Artemis server is left to the listener.
 */
internal val SessionRenewalDetection = createClientPlugin(
    "SessionRenewalDetection",
    ::SessionRenewalDetectionConfig
) {
    val listener = pluginConfig.listener

    on(Send) { request ->
        val call = proceed(request)
        try {
            val sentToken = jwtFromCookieHeader(call.request.headers[HttpHeaders.Cookie])
            val renewedToken = call.response.setCookie().firstOrNull { it.name == "jwt" }?.value
            if (sentToken != null && !renewedToken.isNullOrEmpty()) {
                listener.value.onSessionRenewed(call.request.url, sentToken, renewedToken)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The session goes on with the old token for now, which must not hide the response of the actual request.
            Log.e(TAG, "Could not handle the renewed token", e)
        }
        call
    }
}
