package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import android.content.Intent
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest

/**
 * Opens links from the conversation bubble. The bubble has no navigation of its own, so links into the app are
 * handled by [MainActivity] in its own task, which also handles their login and server checks. All other links and
 * pages open as [AppLinkOpener] opens them.
 */
internal class BubbleLinkOpener(
    private val context: Context
) : LinkOpener {

    override fun openMediaPage(request: MediaPageRequest): Boolean = startLectureMediaPage(context, request)

    override fun openLectureProviderPage(request: MediaPageRequest): Boolean =
        startLectureProviderPage(context, request)

    override fun openLink(url: String) {
        val uri = url.toUri()
        // A malformed media link is rejected here like in the app, instead of being handed on to MainActivity.
        if (isLectureMediaLink(uri) && !validLectureMediaLink(uri)) {
            showInvalidLectureMediaReference(context)
            return
        }
        if (uri.scheme.equals(IN_APP_SCHEME, ignoreCase = true)) {
            val intent = Intent(Intent.ACTION_VIEW, uri, context, MainActivity::class.java)
                // MainActivity is singleTask and already runs in the task of the app. The flag is only defensive:
                // the bubble is a document task of its own, which MainActivity must never join.
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return
        }
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
    }

    private companion object {
        const val IN_APP_SCHEME = "artemis"
    }
}
