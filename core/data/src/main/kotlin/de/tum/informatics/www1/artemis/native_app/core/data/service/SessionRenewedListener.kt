package de.tum.informatics.www1.artemis.native_app.core.data.service

import io.ktor.http.Url

/**
 * Told when the response to a request that carried a session token brought a new one (see
 * [de.tum.informatics.www1.artemis.native_app.core.data.service.impl.SessionRenewalDetection]).
 *
 * Like the [SessionRejectedListener], the listener decides whether the request really went to the configured server and
 * still used the current token.
 */
fun interface SessionRenewedListener {

    /**
     * @param requestUrl the url that was finally requested, after redirects.
     * @param sentToken the token the request carried.
     * @param renewedToken the token that replaces it.
     */
    suspend fun onSessionRenewed(requestUrl: Url, sentToken: String, renewedToken: String)
}
