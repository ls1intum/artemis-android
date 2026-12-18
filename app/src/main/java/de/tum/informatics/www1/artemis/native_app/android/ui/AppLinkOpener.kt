package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.navigation.NavHostController
import de.tum.informatics.www1.artemis.native_app.core.ui.LinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.R as CoreR
import de.tum.informatics.www1.artemis.native_app.core.ui.media.mediaHttpUri

internal class AppLinkOpener(
    private val context: Context,
    private val navController: NavHostController,
) : LinkOpener {
    override fun openMediaPage(
        request: de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest
    ): Boolean = startLectureMediaPage(context, request)

    override fun openLectureProviderPage(
        request: de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest
    ): Boolean = startLectureProviderPage(context, request)

    override fun openLink(url: String) {
        val uri = Uri.parse(url)
        if (isLectureMediaLink(uri)) {
            if (!validLectureMediaLink(uri)) {
                showInvalidLectureMediaReference(context)
                return
            }
            try {
                navController.navigate(uri)
            } catch (_: IllegalArgumentException) {
                showInvalidLectureMediaReference(context)
            } catch (_: IllegalStateException) {
                showInvalidLectureMediaReference(context)
            }
            return
        }
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
    }
}

/** A link to lecture media, which is only opened after [validLectureMediaLink] accepted it. */
internal fun isLectureMediaLink(uri: Uri): Boolean {
    val mediaHost =
        uri.encodedAuthority?.substringAfterLast('@')?.substringBefore(':') == "courses"
    return uri.scheme.equals("artemis", ignoreCase = true) &&
        mediaHost &&
        "lecture-media" in uri.pathSegments
}

internal fun validLectureMediaLink(uri: Uri): Boolean {
    val segments = uri.pathSegments
    if (
        segments.size != 2 ||
            segments[1] != "lecture-media" ||
            segments[0].toLongOrNull()?.let { it > 0 } != true
    )
        return false
    if (uri.authority != "courses" || uri.fragment != null) return false
    if (
        uri.getQueryParameters("referenceType").size != 1 ||
            uri.getQueryParameters("reference").size != 1
    )
        return false
    val type = uri.getQueryParameter("referenceType")
    val reference = uri.getQueryParameter("reference") ?: return false
    if (type !in setOf("slide", "attachment", "lecture-unit") || reference.isBlank())
        return false
    if (
        type == "slide" &&
            reference.startsWith('#') &&
            reference.drop(1).toLongOrNull()?.let { it > 0 } != true
    )
        return false
    return true
}

internal fun showInvalidLectureMediaReference(context: Context) {
    Toast.makeText(context, CoreR.string.lecture_media_invalid, Toast.LENGTH_LONG).show()
}

/**
 * Opens a media page in [LectureMediaActivity], shared by the openers of the app and the conversation bubble.
 * @param newTask opens the page in a task of its own, full screen, e.g. instead of inside the window of a bubble.
 */
internal fun startLectureMediaPage(
    context: Context,
    request: de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest,
    newTask: Boolean = false
): Boolean {
    if (mediaHttpUri(request.url) == null) return false
    return try {
        val intent = LectureMediaActivity.intent(context, request)
        if (newTask || context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

/** Opens a lecture provider page in [LectureWebVideoActivity], shared like [startLectureMediaPage]. */
internal fun startLectureProviderPage(
    context: Context,
    request: de.tum.informatics.www1.artemis.native_app.core.ui.media.MediaPageRequest,
    newTask: Boolean = false
): Boolean {
    if (mediaHttpUri(request.url) == null) return false
    return try {
        val intent =
            Intent(context, LectureWebVideoActivity::class.java)
                .putExtra(LectureWebVideoActivity.URL_EXTRA, request.url)
        LectureMediaActivity.writeMetadata(intent, request)
        if (newTask || context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: android.content.ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
