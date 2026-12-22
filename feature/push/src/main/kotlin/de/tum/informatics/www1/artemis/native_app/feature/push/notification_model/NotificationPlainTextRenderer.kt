package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationText
import io.noties.markwon.Markwon

/**
 * Converts the markdown of a message to the plain text that push notifications show.
 */
class NotificationPlainTextRenderer(context: Context) {

    private val markwon: Markwon = CommunicationNotificationText.createPlainTextMarkwon(context)

    fun toPlainText(markdown: String): String = CommunicationNotificationText.toPlainText(markdown, markwon)
}
