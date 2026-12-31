package de.tum.informatics.www1.artemis.native_app.core.ui

import android.content.Context
import android.content.Intent

/**
 * Shares plain text out of the app through the Android share sheet. The app itself is not excluded, so a link
 * can also be shared into an Artemis conversation.
 */
object ShareText {

    /**
     * The text to share for a titled entity: the title, a blank line and the web link, or only the web link if the
     * title is missing or blank.
     */
    fun titleWithLink(title: String?, webLink: String): String =
        if (title.isNullOrBlank()) webLink else "$title\n\n$webLink"

    fun share(context: Context, text: String, subject: String? = null) {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (subject != null) {
                putExtra(Intent.EXTRA_SUBJECT, subject)
            }
        }

        context.startActivity(
            Intent.createChooser(sendIntent, context.getString(R.string.share_text_chooser_title))
        )
    }
}
