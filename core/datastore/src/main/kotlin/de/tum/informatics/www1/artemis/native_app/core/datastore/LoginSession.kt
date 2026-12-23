package de.tum.informatics.www1.artemis.native_app.core.datastore

import java.security.MessageDigest

/**
 * Names one login of an account: a new login gets a new token and therefore a new session. Only the hash of the
 * token is used, so that the token itself is never kept or compared anywhere else.
 */
object LoginSession {

    /**
     * @return the session of the login that [authToken] belongs to.
     */
    fun of(authToken: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(authToken.toByteArray(Charsets.UTF_8))
            .joinToString(separator = "") { byte -> "%02x".format(byte) }
}
