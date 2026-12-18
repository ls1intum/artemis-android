package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.AppActivityClassNames
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.stopKoin
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * feature/push names the activities of the app as strings, a renamed or unregistered activity would only break taps on
 * notifications, shortcuts and bubbles at runtime.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
@Category(UnitTest::class)
class AppActivityClassNamesTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    // The test application starts Koin for every test.
    @After
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `the class names match the activities`() {
        assertEquals(MainActivity::class.java.name, AppActivityClassNames.MAIN_ACTIVITY)
        assertEquals(ConversationBubbleActivity::class.java.name, AppActivityClassNames.CONVERSATION_BUBBLE_ACTIVITY)
    }

    @Test
    fun `the explicit intents resolve to registered activities`() {
        listOf(AppActivityClassNames.MAIN_ACTIVITY, AppActivityClassNames.CONVERSATION_BUBBLE_ACTIVITY).forEach { className ->
            val intent = Intent().setClassName(context, className)
            val resolved = checkNotNull(context.packageManager.resolveActivity(intent, 0)) { "$className is not registered" }
            assertEquals(className, resolved.activityInfo.name)
            assertEquals(context.packageName, resolved.activityInfo.packageName)
        }
    }
}
