package de.tum.informatics.www1.artemis.native_app.feature.push.notification_model

import android.content.Context
import android.util.Log
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.CommunicationNotificationText
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.NotificationTargetManager
import io.noties.markwon.Markwon

private const val TAG = "CourseNotificationInApp"

/**
 * The in-app deep link that tapping the push notification for this course notification opens,
 * or null if the notification has no target the app can open.
 */
fun CourseNotificationDTO.inAppDeeplink(): String? = try {
    NotificationTargetManager.getInAppDeeplink(this)
} catch (e: Exception) {
    Log.e(TAG, "Could not determine the target of notification $notificationId", e)
    null
}

/**
 * Converts the markdown of a message to the plain text that push notifications show.
 */
class NotificationPlainTextRenderer(context: Context) {

    private val markwon: Markwon = CommunicationNotificationText.createPlainTextMarkwon(context)

    fun toPlainText(markdown: String): String = CommunicationNotificationText.toPlainText(markdown, markwon)
}
