package de.tum.informatics.www1.artemis.native_app.core.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent

/**
 * Opens links that leave the current screen. Links can come from untrusted content such as messages,
 * so only a fixed set of schemes is launched, and a missing or refusing target never crashes the app.
 */
object ExternalLinkLauncher {

    /**
     * Opens [uri]: http and https in a Custom Tab, artemis links in this app and mailto links in an
     * email app. Any other scheme is not launched.
     *
     * @param customTabsIntent the Custom Tab used for http and https links.
     * @return true if the link was handed to an activity, false if it was not opened.
     */
    fun open(
        context: Context,
        uri: Uri,
        customTabsIntent: CustomTabsIntent = CustomTabsIntent.Builder().build()
    ): Boolean {
        // Intent filters match schemes case-sensitively, so the scheme is lower-cased for the launch as well.
        val normalizedUri = uri.normalizeScheme()
        return when (normalizedUri.scheme) {
            "http", "https" -> launch(context) {
                addNewTaskFlagIfNeeded(context, customTabsIntent.intent)
                customTabsIntent.launchUrl(context, normalizedUri)
            }

            "artemis" -> launch(context) {
                val intent = Intent(Intent.ACTION_VIEW, normalizedUri).setPackage(context.packageName)
                addNewTaskFlagIfNeeded(context, intent)
                context.startActivity(intent)
            }

            "mailto" -> launch(context) {
                val intent = Intent(Intent.ACTION_SENDTO, normalizedUri)
                addNewTaskFlagIfNeeded(context, intent)
                context.startActivity(intent)
            }

            else -> false
        }
    }

    /**
     * Tells the user that a link could not be opened.
     */
    fun showLinkCannotBeOpened(context: Context) {
        Toast.makeText(context, R.string.link_cannot_be_opened, Toast.LENGTH_LONG).show()
    }

    private fun launch(context: Context, start: () -> Unit): Boolean {
        return try {
            start()
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun addNewTaskFlagIfNeeded(context: Context, intent: Intent) {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
