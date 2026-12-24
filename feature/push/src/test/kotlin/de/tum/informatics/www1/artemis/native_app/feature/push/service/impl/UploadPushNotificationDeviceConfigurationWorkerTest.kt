package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl

import androidx.work.ListenableWorker.Result
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class UploadPushNotificationDeviceConfigurationWorkerTest {

    private companion object {
        private const val SERVER_URL = "https://artemis.example.org"
        private const val OTHER_SERVER_URL = "https://other.example.org"
    }

    private val currentServerUrl = MutableStateFlow(SERVER_URL)
    private val firebaseMessaging: FirebaseMessaging = mockk()
    private val configurationService: PushNotificationConfigurationService = mockk(relaxed = true)
    private val settingsService: NotificationSettingsService = mockk()

    @Before
    fun setUp() {
        mockkStatic(FirebaseMessaging::class)
        every { FirebaseMessaging.getInstance() } returns firebaseMessaging
        every { firebaseMessaging.token } returns Tasks.forResult("firebase-token")
        every { configurationService.getArePushNotificationsEnabledFlow(SERVER_URL) } returns flowOf(true)
        coEvery {
            settingsService.uploadPushNotificationDeviceConfigurationsToServer(any(), any(), any(), any())
        } returns NetworkResponse.Response(mockk())
    }

    @After
    fun tearDown() {
        unmockkStatic(FirebaseMessaging::class)
    }

    @Test
    fun `a missing firebase token is requested again later`() = runTest {
        every { firebaseMessaging.token } returns Tasks.forException(Exception("unavailable"))

        assertEquals(Result.retry(), createWorker().doWork())
    }

    @Test
    fun `nothing is registered after push notifications were turned off`() = runTest {
        every { configurationService.getArePushNotificationsEnabledFlow(SERVER_URL) } returns flowOf(false)

        assertEquals(Result.success(), createWorker().doWork())
        coVerify(exactly = 0) {
            settingsService.uploadPushNotificationDeviceConfigurationsToServer(any(), any(), any(), any())
        }
    }

    @Test
    fun `the registered token is stored so that the device can be unsubscribed`() = runTest {
        assertEquals(Result.success(), createWorker().doWork())
        coVerify { configurationService.storeFirebaseToken("firebase-token") }
    }

    @Test
    fun `after a change of the server only the new server is used`() = runTest {
        every { firebaseMessaging.token } answers {
            currentServerUrl.value = OTHER_SERVER_URL
            Tasks.forResult("firebase-token")
        }

        listOf(true, false).forEach { isEnabledOnOtherServer ->
            currentServerUrl.value = SERVER_URL
            every { configurationService.getArePushNotificationsEnabledFlow(OTHER_SERVER_URL) } returns
                    flowOf(isEnabledOnOtherServer)
            assertEquals(Result.success(), createWorker().doWork())
        }

        // Only the first run registers, on the second one push notifications are disabled on the new server.
        coVerify(exactly = 1) {
            settingsService.uploadPushNotificationDeviceConfigurationsToServer(OTHER_SERVER_URL, any(), any(), any())
        }
        coVerify(exactly = 0) {
            settingsService.uploadPushNotificationDeviceConfigurationsToServer(SERVER_URL, any(), any(), any())
        }
    }

    private fun createWorker() = UploadPushNotificationDeviceConfigurationWorker(
        appContext = mockk(relaxed = true),
        params = mockk(relaxed = true),
        notificationConfigurationService = configurationService,
        notificationSettingsService = settingsService,
        serverConfigurationService = mockk<ServerConfigurationService> {
            every { serverUrl } returns currentServerUrl
        },
        accountService = mockk<AccountService> {
            every { authenticationData } returns flowOf(
                AccountService.AuthenticationData.LoggedIn(authToken = "token", username = "user")
            )
        },
        appVersionProvider = mockk(relaxed = true)
    )
}
