package de.tum.informatics.www1.artemis.native_app.feature.push.ui

import android.Manifest
import android.app.Application
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationConfigurationServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.IOException
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PushNotificationFailedRegistrationTest {

    @get:Rule
    val compose = createComposeRule()

    private val results = ArrayDeque<PushNotificationUpdateResult>()
    private val updates = mutableListOf<Boolean>()

    @Test
    fun `a device without a firebase token is told apart from a failed upload`() = runTest {
        mockkStatic(FirebaseMessaging::class)
        try {
            val firebaseMessaging = mockk<FirebaseMessaging>(relaxed = true)
            every { FirebaseMessaging.getInstance() } returns firebaseMessaging
            val settingsService = mockk<NotificationSettingsService>()
            coEvery {
                settingsService.uploadPushNotificationDeviceConfigurationsToServer(any(), any(), any(), any())
            } returns NetworkResponse.Failure(IOException())
            val service = PushNotificationConfigurationServiceImpl(
                context = ApplicationProvider.getApplicationContext(),
                notificationSettingsService = settingsService,
                appVersionProvider = object : AppVersionProvider {
                    override val appVersion: AppVersion = AppVersion.UNKNOWN
                }
            )

            every { firebaseMessaging.token } returns Tasks.forException(IOException("SERVICE_NOT_AVAILABLE"))
            assertEquals(
                PushNotificationUpdateResult.DeviceNotRegistered,
                service.updateArePushNotificationEnabled(true, SERVER, "token")
            )

            every { firebaseMessaging.token } returns Tasks.forResult("firebase-token")
            assertEquals(
                PushNotificationUpdateResult.Failed,
                service.updateArePushNotificationEnabled(true, SERVER, "token")
            )
        } finally {
            unmockkStatic(FirebaseMessaging::class)
        }
    }

    @Test
    fun `the dialog explains that the device could not be registered and retries`() {
        results += PushNotificationUpdateResult.DeviceNotRegistered
        results += PushNotificationUpdateResult.Successful
        show()

        compose.onNode(isToggleable()).performClick()
        compose
            .onNodeWithText("This device could not be registered for push notifications.", substring = true)
            .assertIsDisplayed()
        compose.onNodeWithText("Try again").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("Syncing failed!").assertDoesNotExist()
        assertEquals(listOf(true, true), updates)
    }

    private fun show() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>())
            .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val serverConfigurationService = mockk<ServerConfigurationService>()
        every { serverConfigurationService.serverUrl } returns flowOf(SERVER)
        val accountService = mockk<AccountService>()
        every { accountService.authenticationData } returns flowOf(
            AccountService.AuthenticationData.LoggedIn(authToken = "token", username = "ada")
        )
        val configurationService = mockk<PushNotificationConfigurationService>()
        every { configurationService.getArePushNotificationsEnabledFlow(any()) } returns flowOf(false)
        coEvery { configurationService.updateArePushNotificationEnabled(any(), any(), any()) } answers {
            updates += firstArg<Boolean>()
            results.removeFirst()
        }
        val viewModel = PushNotificationSettingsViewModel(
            serverConfigurationService = serverConfigurationService,
            accountService = accountService,
            pushNotificationConfigurationService = configurationService
        )
        compose.setContent {
            MaterialTheme {
                PushNotificationSettingsUi(modifier = Modifier, viewModel = viewModel)
            }
        }
    }

    private companion object {
        const val SERVER = "https://artemis.example"
    }
}
