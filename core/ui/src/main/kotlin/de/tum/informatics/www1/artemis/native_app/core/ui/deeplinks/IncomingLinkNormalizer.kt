package de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks

import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri

/**
 * Rewrites incoming links before they are handed to the navigation.
 */
object IncomingLinkNormalizer {

    private const val IN_APP_SCHEME = "artemis"
    private const val COURSES_HOST = "courses"

    // "/{courseId}/messages" of "artemis://courses/{courseId}/messages"
    private val bareMessagesPath = Regex("^/([0-9]+)/messages/?$")

    /**
     * `artemis://courses/{courseId}/messages` without any conversation, user or post would otherwise
     * match the conversation links with all arguments missing and open the exercises tab.
     * It is rewritten to the course communication link. All other links are returned unchanged.
     */
    fun normalize(uri: Uri?): Uri? {
        if (uri == null || uri.scheme != IN_APP_SCHEME || uri.host != COURSES_HOST || !uri.query.isNullOrEmpty()) {
            return uri
        }

        val courseId = bareMessagesPath.find(uri.path.orEmpty())?.groupValues?.get(1)?.toLongOrNull() ?: return uri
        return CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId).toUri()
    }

    /**
     * Applies [normalize] to the data of the [intent]. Must be used for every intent that reaches the app,
     * on start as well as while the app is running.
     */
    fun normalizeIntent(intent: Intent?) {
        intent?.let { it.data = normalize(it.data) }
    }
}
