package de.tum.informatics.www1.artemis.native_app.core.ui.remote_resources

import android.content.ComponentName
import android.content.Context
import android.content.Intent

/**
 * The chooser for a file of the app, without the app itself: it takes files of other apps for its conversations, but
 * rejects its own ones, so choosing it would do nothing.
 */
internal fun createFileShareChooser(context: Context, shareIntent: Intent, title: String): Intent {
    val ownTargets = context.packageManager
        .queryIntentActivities(Intent(shareIntent).setPackage(context.packageName), 0)
        .map { target -> ComponentName(target.activityInfo.packageName, target.activityInfo.name) }
    return Intent.createChooser(shareIntent, title)
        .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, ownTargets.toTypedArray())
}
