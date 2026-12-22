package de.tum.informatics.www1.artemis.native_app.core.ui

import android.content.Context
import android.content.Intent

/**
 * Shares plain text out of the app through the Android share sheet. The app itself is not excluded, so a link
 * can also be shared into an Artemis conversation.
 */
object ShareText {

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
