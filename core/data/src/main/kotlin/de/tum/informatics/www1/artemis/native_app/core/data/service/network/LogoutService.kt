package de.tum.informatics.www1.artemis.native_app.core.data.service.network

import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import io.ktor.http.HttpStatusCode

interface LogoutService {

    /**
     * Makes the server end the session of [authToken], which is not accepted anymore afterwards. The local session is
     * not touched.
     */
    suspend fun logout(serverUrl: String, authToken: String): NetworkResponse<HttpStatusCode>
}
