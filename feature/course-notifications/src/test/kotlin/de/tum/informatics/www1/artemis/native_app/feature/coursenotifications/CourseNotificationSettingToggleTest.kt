package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications

import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.CourseNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.settingsDescription
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.settings.NotificationSettingToggle
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationSettingToggleTest : BaseComposeTest() {

    @Test
    fun `a setting explains when the notification is sent`() {
        composeTestRule.setContent {
            NotificationSettingToggle(
                type = CourseNotificationType.ADDED_TO_CHANNEL_NOTIFICATION,
                enabled = true,
                onToggle = {}
            )
        }

        composeTestRule.onNodeWithText("Added to Channel").assertExists()
        composeTestRule.onNodeWithText("Someone added you to a channel.").assertExists()
    }

    @Test
    fun `every known type has its own description`() {
        val knownTypes = CourseNotificationType.entries - CourseNotificationType.UNKNOWN
        var descriptions = emptyList<String>()
        composeTestRule.setContent { descriptions = knownTypes.map { it.settingsDescription() } }
        composeTestRule.waitForIdle()

        assertEquals(knownTypes.size, descriptions.filter { it.isNotBlank() }.toSet().size)
    }
}
