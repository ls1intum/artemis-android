package de.tum.informatics.www1.artemis.native_app.feature.login.custom_instance_selection

/**
 * Result of normalizing the server url a user typed on the custom instance screen.
 */
internal sealed interface NormalizedServerUrl {

    /**
     * Nothing has been entered yet. No reachability check should be made.
     */
    data object Blank : NormalizedServerUrl

    /**
     * The input cannot be used as an Artemis server url, e.g. because of an unsupported scheme.
     */
    data object Invalid : NormalizedServerUrl

    /**
     * The input can be used. [url] always starts with `http://` or `https://`.
     */
    data class Valid(val url: String) : NormalizedServerUrl
}

/**
 * Turns the text from the custom instance text field into an absolute server url.
 *
 * Without this, an input like `artemis.example.org` is treated as a relative url and the
 * reachability check is sent to `localhost`.
 */
internal object ServerUrlNormalizer {

    private const val HTTPS_SCHEME = "https"
    private const val HTTP_SCHEME = "http"

    private val explicitSchemeWithAuthority = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*)://")

    // A scheme without "//", e.g. "mailto:" or "javascript:".
    private val explicitSchemeWithoutAuthority = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

    // "host:8443" or "host:8443/path" also starts like a scheme, but is a host with a port.
    private val hostWithPort = Regex("^[^/:@]+:[0-9]+(?:[/?#].*)?$")

    fun normalize(input: String): NormalizedServerUrl {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return NormalizedServerUrl.Blank
        }

        val candidate = when {
            trimmed.startsWith("//") -> "$HTTPS_SCHEME:$trimmed"
            else -> {
                val schemeMatch = explicitSchemeWithAuthority.find(trimmed)
                if (schemeMatch != null) {
                    val scheme = schemeMatch.groupValues[1].lowercase()
                    if (scheme != HTTPS_SCHEME && scheme != HTTP_SCHEME) {
                        return NormalizedServerUrl.Invalid
                    }
                    scheme + trimmed.substring(schemeMatch.groupValues[1].length)
                } else if (!hostWithPort.matches(trimmed) && explicitSchemeWithoutAuthority.containsMatchIn(trimmed)) {
                    return NormalizedServerUrl.Invalid
                } else {
                    "$HTTPS_SCHEME://$trimmed"
                }
            }
        }

        if (!hasHost(candidate)) {
            return NormalizedServerUrl.Invalid
        }

        return NormalizedServerUrl.Valid(candidate)
    }

    /**
     * Checks the authority of an absolute url for a host. Internationalized host names are allowed,
     * the http client converts them itself.
     */
    private fun hasHost(url: String): Boolean {
        val authority = url
            .substringAfter("://")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
        val host = authority
            .substringAfterLast('@')
            .substringBefore(':')
        return host.isNotBlank() && host.none { it.isWhitespace() }
    }
}
