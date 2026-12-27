package de.tum.informatics.www1.artemis.native_app.feature.push.ui

import android.Manifest
import android.app.Activity
import android.app.Application
import android.app.NotificationManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.Lifecycle
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PushNotificationPermissionTest {

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var requests = 0
    private val updates = mutableListOf<Boolean>()

    @Test
    fun `the switch is on if notifications are enabled and permitted`() {
        setPermission(isGranted = true)
        setContent(areNotificationsEnabled = true)

        compose.onNode(isToggleable()).assertIsOn()
    }

    @Test
    fun `the switch is off if the permission was withdrawn`() {
        setPermission(isGranted = false)
        setContent(areNotificationsEnabled = true)

        compose.onNode(isToggleable()).assertIsOff()
    }

    @Test
    fun `a blocked permission leads to the system settings`() {
        setPermission(isGranted = false)
        setContent(areNotificationsEnabled = false)

        compose.onNode(isToggleable()).performClick()

        assertEquals(1, requests)
        compose.onNodeWithText("Notifications are blocked").assertIsDisplayed()
        compose.onNodeWithText("Open settings").performClick()
        compose.waitForIdle()
        val intent = shadowOf(compose.activity as Activity).nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, intent.action)
        assertEquals(compose.activity.packageName, intent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
        compose.onNodeWithText("Notifications are blocked").assertDoesNotExist()
    }

    @Test
    fun `a permission that can be requested again does not lead to the system settings`() {
        setPermission(isGranted = false)
        setContent(areNotificationsEnabled = false, canRequestAgain = true)

        compose.onNode(isToggleable()).performClick()

        assertEquals(1, requests)
        compose.onNodeWithText("Notifications are blocked").assertDoesNotExist()
    }

    @Test
    @Config(sdk = [30])
    fun `notifications that are turned off in the settings of older versions lead there as well`() {
        val notificationManager = shadowOf(compose.activity.getSystemService(NotificationManager::class.java))
        notificationManager.setNotificationsEnabled(false)
        setContent(areNotificationsEnabled = true)
        compose.onNode(isToggleable()).assertIsOff()

        compose.onNode(isToggleable()).performClick()
        compose.onNodeWithText("Notifications are blocked").assertIsDisplayed()
        compose.onNodeWithText("Open settings").performClick()

        // The user returns from the settings.
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        notificationManager.setNotificationsEnabled(true)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        compose.waitForIdle()

        compose.onNode(isToggleable()).assertIsOn()
        assertEquals(listOf(true), updates)
    }

    private fun setPermission(isGranted: Boolean) {
        val application = shadowOf(compose.activity.application as Application)
        if (isGranted) {
            application.grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            application.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    private fun setContent(areNotificationsEnabled: Boolean, canRequestAgain: Boolean = false) {
        val registryOwner = object : ActivityResultRegistryOwner {
            override val activityResultRegistry = object : ActivityResultRegistry() {
                override fun <I, O> onLaunch(
                    requestCode: Int,
                    contract: ActivityResultContract<I, O>,
                    input: I,
                    options: ActivityOptionsCompat?
                ) {
                    requests++
                    shadowOf(compose.activity.packageManager).setShouldShowRequestPermissionRationale(
                        Manifest.permission.POST_NOTIFICATIONS,
                        canRequestAgain
                    )
                    dispatchResult(requestCode, false)
                }
            }
        }
        compose.setContent {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides registryOwner) {
                MaterialTheme {
                    PushNotificationSettingsUi(
                        modifier = Modifier,
                        viewModel = createViewModel(areNotificationsEnabled)
                    )
                }
            }
        }
    }

    private fun createViewModel(areNotificationsEnabled: Boolean): PushNotificationSettingsViewModel {
        val serverConfigurationService = mockk<ServerConfigurationService>()
        every { serverConfigurationService.serverUrl } returns flowOf("https://artemis.example.org")
        val pushNotificationConfigurationService = mockk<PushNotificationConfigurationService>()
        every {
            pushNotificationConfigurationService.getArePushNotificationsEnabledFlow(any())
        } returns flowOf(areNotificationsEnabled)
        coEvery {
            pushNotificationConfigurationService.updateArePushNotificationEnabled(any(), any(), any())
        } answers {
            updates += firstArg<Boolean>()
            PushNotificationUpdateResult.Successful
        }
        val accountService = mockk<AccountService>()
        every { accountService.authenticationData } returns flowOf(
            AccountService.AuthenticationData.LoggedIn(authToken = "token", username = "ada")
        )

        return PushNotificationSettingsViewModel(
            serverConfigurationService = serverConfigurationService,
            accountService = accountService,
            pushNotificationConfigurationService = pushNotificationConfigurationService
        )
    }
}
