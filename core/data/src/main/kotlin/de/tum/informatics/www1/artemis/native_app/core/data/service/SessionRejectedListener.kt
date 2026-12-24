package de.tum.informatics.www1.artemis.native_app.core.data.service

import io.ktor.http.Url

/**
 * Told when a request that carried a session token was answered with 401 by what looks like the Artemis
 * server (see [de.tum.informatics.www1.artemis.native_app.core.data.service.impl.SessionRejectionDetection]).
 * That means the server ended the session or no longer accepts the token.
 *
 * The listener decides whether the request really went to the configured server and still used the
 * current token, because the HTTP layer knows neither.
 */
fun interface SessionRejectedListener {

    /**
     * @param requestUrl the url that was finally requested, after redirects.
     * @param rejectedToken the token the rejected request carried.
     */
    suspend fun onSessionRejected(requestUrl: Url, rejectedToken: String)
}
