package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui

import androidx.core.net.toUri
import androidx.navigation.NavController
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks

/**
 * Opens the target of a notification from the course the notification list was shown in. A notification that
 * targets this course itself leaves the course as it is.
 */
internal fun NavController.openNotificationDeeplink(courseId: Long, deeplink: String) {
    if (deeplink == CourseDeeplinks.ToCourse.inAppLink(courseId)) return

    try {
        navigate(deeplink.toUri())
    } catch (_: IllegalArgumentException) {
        // The link does not match any destination of the app, the course stays open.
    }
}
