package de.tum.informatics.www1.artemis.native_app.core.ui.media

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import java.security.MessageDigest

enum class MediaPageKind {
    PDF,
    VIDEO,
}

/**
 * Transient private activity handoff, matching the existing provider flow. Never contains an auth
 * token.
 */
data class MediaPageRequest(
    val url: String,
    val title: String,
    val identity: String,
    val scope: String,
    val kind: MediaPageKind,
    /** What the user has to confirm before the page shares its file. */
    val shareNotice: ShareNotice,
    val initialPage: Int? = null,
    val description: String? = null,
    val relatedPdf: MediaPageRequest? = null,
    /** Gets a PUT request after the PDF was loaded, so that the server completes its lecture units. */
    val completionUrl: String? = null,
)

fun mediaPageScope(session: ArtemisContext): String =
    MessageDigest.getInstance("SHA-256")
        .digest(
            "${(session as? ArtemisContext.LoggedIn)?.loginName.orEmpty()}|${normalizedMediaOrigin(session.serverUrl)}"
                .toByteArray()
        )
        .joinToString("") { "%02x".format(it) }
