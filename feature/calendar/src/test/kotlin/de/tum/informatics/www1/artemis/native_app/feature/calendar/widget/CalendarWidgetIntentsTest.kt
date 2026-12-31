package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.session.NotificationSession
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertFalse

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CalendarWidgetIntentsTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val token = SessionToken("https://artemis.example/", "user", 1)

    @Test
    fun `a course is opened in this app for the session of the widget`() {
        val intent = CalendarWidgetIntents.openCourse(context, 3, token)

        assertEquals("artemis://courses/3", intent.dataString)
        assertEquals(context.packageName, intent.component?.packageName)
        assertEquals(token, NotificationSession.read(intent))
    }

    @Test
    fun `different sessions and widgets never share an intent`() {
        val course = CalendarWidgetIntents.openCourse(context, 3, token)
        assertFalse(course.filterEquals(CalendarWidgetIntents.openCourse(context, 3, token.copy(generation = 2))))

        val choice = CalendarWidgetIntents.chooseCourse(context, 1)
        assertFalse(choice.filterEquals(CalendarWidgetIntents.chooseCourse(context, 2)))
        assertEquals(1, choice.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0))
    }
}
