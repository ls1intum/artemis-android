package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession

/**
 * The screens a widget opens. All intents are explicit, so that no other app can receive them.
 */
object CalendarWidgetIntents {

    private const val UI_PACKAGE = "de.tum.informatics.www1.artemis.native_app.android.ui"
    private const val MAIN_ACTIVITY = "$UI_PACKAGE.MainActivity"
    private const val CONFIGURATION_ACTIVITY = "$UI_PACKAGE.CalendarWidgetConfigurationActivity"

    fun openApp(context: Context): Intent = Intent(Intent.ACTION_MAIN).setClassName(context, MAIN_ACTIVITY)

    /**
     * Names the session like the intent of a notification, so that a widget that still shows the course of an ended
     * session only opens the app.
     */
    fun openCourse(context: Context, courseId: Long, token: SessionToken): Intent = NotificationSession
        .put(Intent(Intent.ACTION_VIEW, CourseDeeplinks.ToCourse.inAppLink(courseId).toUri()), token)
        .setClassName(context, MAIN_ACTIVITY)
        // Extras are not part of the identity of a PendingIntent, and two sessions must never share one.
        .setIdentifier("calendar_widget:$courseId:${NotificationSession.identity(token)}")

    fun chooseCourse(context: Context, widgetId: Int): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
        .setClassName(context, CONFIGURATION_ACTIVITY)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
        .setIdentifier("calendar_widget:$widgetId")
}
