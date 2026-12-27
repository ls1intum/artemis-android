package de.tum.informatics.www1.artemis.native_app.core.data

import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMessageBuilder

fun HttpMessageBuilder.cookieAuth(token: String): Unit =
    header(HttpHeaders.Cookie, "jwt=$token")

/**
 * Reads the token back out of a Cookie header written by [cookieAuth]. Returns null if the header has no
 * non-empty jwt cookie.
 */
internal fun jwtFromCookieHeader(cookieHeader: String?): String? =
    cookieHeader
        ?.split(';')
        ?.map { it.trim() }
        ?.firstOrNull { it.startsWith("jwt=") }
        ?.removePrefix("jwt=")
        ?.takeIf { it.isNotEmpty() }
