package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ExerciseDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationListUi
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.TEST_TAG_NOTIFICATION_CLOSE_BUTTON
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.TEST_TAG_NOTIFICATION_SETTINGS_BUTTON
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.TEST_TAG_NO_NOTIFICATIONS
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.TEST_TAG_PUSH_SETUP
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.TEST_TAG_PUSH_SETUP_PROGRESS
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.TEST_TAG_PUSH_SETUP_REGISTER
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.TEST_TAG_PUSH_SETUP_SKIP
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.testTagForFilter
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.testTagForNotification
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationFilter
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private const val TEST_TAG_AUTHOR_ICON = "TEST_TAG_AUTHOR_ICON"

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationListUiTest : BaseComposeTest() {

    private val page = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)
    private val post = page[0]
    private val exercise = page[1]

    private val openedLinks = mutableListOf<String>()
    private val selectedFilters = mutableListOf<NotificationFilter>()
    private var openedSettings = 0
    private var closed = 0
    private var registeredPushNotifications = 0
    private var skippedPushSetup = 0
    private var dismissedRegistrationFailure = 0

    private fun setUi(
        notifications: List<CourseNotificationDTO>,
        filter: NotificationFilter = NotificationFilter.COMMUNICATION,
        showPushNotificationSetup: Boolean = false,
        isRegistering: Boolean = false,
        failedRegistration: PushNotificationUpdateResult? = null
    ) {
        composeTestRule.setContent {
            CourseNotificationListUi(
                notifications = DataState.Success(notifications),
                filter = filter,
                showPushNotificationSetup = showPushNotificationSetup,
                isRegistering = isRegistering,
                failedRegistration = failedRegistration,
                onSelectFilter = { selectedFilters += it },
                onRetry = {},
                onClose = { closed++ },
                onOpenSettings = { openedSettings++ },
                onRegisterPushNotifications = { registeredPushNotifications++ },
                onSkipPushNotificationSetup = { skippedPushSetup++ },
                onDismissRegistrationFailed = { dismissedRegistrationFailure++ },
                onOpenDeeplink = { openedLinks += it },
                authorIcon = { Box(Modifier.size(50.dp).testTag(TEST_TAG_AUTHOR_ICON)) }
            )
        }
    }

    @Test
    fun `tapping a message opens its conversation`() {
        setUi(listOf(post))

        composeTestRule.onNodeWithText("Is the deadline tomorrow?").assertIsDisplayed()
        composeTestRule.onNodeWithTag(testTagForNotification(post.notificationId)).performClick()

        assertEquals(listOf(CommunicationDeeplinks.ToCourseCommunication.inAppLink(7, 12)), openedLinks)
    }

    @Test
    fun `tapping an exercise notification opens the exercise`() {
        setUi(listOf(exercise), filter = NotificationFilter.GENERAL)

        composeTestRule.onNodeWithTag(testTagForNotification(exercise.notificationId)).performClick()

        assertEquals(listOf(ExerciseDeeplinks.ToExercise.inAppLink(7, 3301)), openedLinks)
    }

    @Test
    fun `a notification without a target cannot be tapped`() {
        // Like on iOS, a message without its conversation has no target.
        val withoutTarget = CourseNotificationFixtures.notification(
            notificationId = 11,
            type = "newPostNotification",
            category = "COMMUNICATION",
            parameters = """{"postId":3,"postMarkdownContent":"Hello"}"""
        )
        setUi(listOf(withoutTarget))

        composeTestRule.onNodeWithTag(testTagForNotification(11)).assertHasNoClickAction()
    }

    @Test
    fun `a notification with a target can be tapped`() {
        setUi(listOf(post))

        composeTestRule.onNodeWithTag(testTagForNotification(post.notificationId)).assertHasClickAction()
    }

    @Test
    fun `the gear opens the notification settings`() {
        setUi(listOf(post))

        composeTestRule.onNodeWithTag(TEST_TAG_NOTIFICATION_SETTINGS_BUTTON).performClick()

        assertEquals(1, openedSettings)
    }

    @Test
    fun `the push setup is shown only when push notifications are not set up`() {
        setUi(listOf(post), showPushNotificationSetup = false)

        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP).assertDoesNotExist()
    }

    @Test
    fun `the push setup registers or skips`() {
        setUi(listOf(post), showPushNotificationSetup = true)

        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP).assertIsDisplayed()
        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP_REGISTER).performClick()
        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP_SKIP).performClick()

        assertEquals(1, registeredPushNotifications)
        assertEquals(1, skippedPushSetup)
        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP_PROGRESS).assertDoesNotExist()
    }

    @Test
    fun `while registering the push setup shows progress and cannot be used`() {
        setUi(listOf(post), showPushNotificationSetup = true, isRegistering = true)

        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP_PROGRESS).performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP_REGISTER).assertIsNotEnabled()
        composeTestRule.onNodeWithTag(TEST_TAG_PUSH_SETUP_SKIP).assertIsNotEnabled()
    }

    @Test
    fun `a failed registration is shown until it is dismissed`() {
        setUi(
            listOf(post),
            showPushNotificationSetup = true,
            failedRegistration = PushNotificationUpdateResult.Failed
        )

        composeTestRule.onNodeWithText("Syncing failed!").assertIsDisplayed()
        composeTestRule.onNodeWithText("Cancel", ignoreCase = true).performClick()

        assertEquals(1, dismissedRegistrationFailure)
        assertEquals(0, registeredPushNotifications)
    }

    @Test
    fun `a device that could not be registered can be registered again`() {
        setUi(
            listOf(post),
            showPushNotificationSetup = true,
            failedRegistration = PushNotificationUpdateResult.DeviceNotRegistered
        )

        composeTestRule
            .onNodeWithText("This device could not be registered for push notifications.", substring = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Try again").performClick()

        assertEquals(1, dismissedRegistrationFailure)
        assertEquals(1, registeredPushNotifications)
    }

    @Test
    fun `the close button closes the list`() {
        setUi(listOf(post))

        composeTestRule.onNodeWithTag(TEST_TAG_NOTIFICATION_CLOSE_BUTTON).performClick()

        assertEquals(1, closed)
    }

    @Test
    fun `the push setup shows the iOS information`() {
        setUi(emptyList(), showPushNotificationSetup = true)

        composeTestRule
            .onNodeWithText("Additional", substring = true)
            .assertExists()
    }

    @Test
    fun `a message shows its author`() {
        setUi(listOf(post))

        composeTestRule.onNodeWithTag(TEST_TAG_AUTHOR_ICON, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `selecting a filter is passed on and an empty filter shows the hint`() {
        setUi(emptyList())

        composeTestRule.onNodeWithTag(TEST_TAG_NO_NOTIFICATIONS).assertIsDisplayed()
        composeTestRule.onNodeWithText("No Notifications").assertIsDisplayed()
        composeTestRule.onNodeWithTag(testTagForFilter(NotificationFilter.GENERAL)).performClick()

        assertEquals(listOf(NotificationFilter.GENERAL), selectedFilters)
    }
}
