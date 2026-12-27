package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.content.Context
import android.util.Base64
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import com.google.android.gms.tasks.Tasks
import com.google.firebase.messaging.FirebaseMessaging
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProvider
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.NormalizedAppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationConfigurationServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.UploadPushNotificationDeviceConfigurationWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import io.ktor.http.HttpStatusCode
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.crypto.SecretKey
import javax.crypto.spec.SecretKeySpec

private const val SERVER = "https://artemis.example"

/**
 * The push notification setup counts as skipped per server and user like in the iOS app: a user without a stored
 * value counts as skipped, skipping stores it, a successful registration clears it for the user of the token.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PushNotificationSetupSkippedTest {

    private fun jwtOf(subject: String): String {
        val flags = Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP
        val header = Base64.encodeToString("""{"alg":"HS256","typ":"JWT"}""".toByteArray(), flags)
        val payload = Base64.encodeToString("""{"sub":"$subject"}""".toByteArray(), flags)
        return "$header.$payload.c2lnbmF0dXJl"
    }

    @Test
    fun `the user of a token is its subject, a token that is no JWT has none`() {
        assertEquals("ada", pushNotificationUsernameOf(jwtOf("ada")))
        assertNull(pushNotificationUsernameOf("not a token"))
    }

    @Test
    fun `the stored skip belongs to one user on one server`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        seedStore(context) { data ->
            // Push notifications are enabled on this device for the server, which does not decide for any user.
            data[booleanPreferencesKey("push_enabled_$SERVER")] = true
            data[booleanPreferencesKey("push_setup_skipped_$SERVER|ada")] = false
        }
        val service = PushNotificationConfigurationServiceImpl(
            context = context,
            notificationSettingsService = UnusedNotificationSettingsService,
            appVersionProvider = object : AppVersionProvider {
                override val appVersion: AppVersion = AppVersion.UNKNOWN
            }
        )

        assertFalse(service.getIsPushNotificationSetupSkippedFlow(SERVER, "ada").first())
        // A second user on the same server without a stored value sees the setup.
        assertTrue(service.getIsPushNotificationSetupSkippedFlow(SERVER, "alan").first())
        assertTrue(service.getIsPushNotificationSetupSkippedFlow("https://other.example", "ada").first())

        service.setPushNotificationSetupSkipped(SERVER, "alan", isSkipped = true)
        service.setPushNotificationSetupSkipped(SERVER, "grace", isSkipped = false)

        assertTrue(service.getIsPushNotificationSetupSkippedFlow(SERVER, "alan").first())
        assertFalse(service.getIsPushNotificationSetupSkippedFlow(SERVER, "grace").first())
        // The first user's value is kept.
        assertFalse(service.getIsPushNotificationSetupSkippedFlow(SERVER, "ada").first())
    }

    /**
     * Writes the store of the service before the service opens it, and closes it again, since only one DataStore may
     * use the file at a time.
     */
    private suspend fun seedStore(context: Context, seed: (MutablePreferences) -> Unit) {
        val scope = CoroutineScope(Dispatchers.IO + Job())
        val store = PreferenceDataStoreFactory.create(scope = scope) {
            context.preferencesDataStoreFile("push_notifications_store")
        }
        store.edit(seed)
        scope.coroutineContext.job.cancelAndJoin()
    }

    @Test
    fun `a successful registration clears the skip of the token's user only`() = runTest {
        val service = RecordingConfigurationService(enabled = true)

        service.storePushNotificationRegistrationSucceeded(SERVER, jwtOf("ada"))
        service.storePushNotificationRegistrationSucceeded(SERVER, "not a token")

        assertEquals(listOf(Triple(SERVER, "ada", false)), service.storedSkips)
    }

    @Test
    fun `leaving the setup with push notifications disabled skips it for the user`() = runTest {
        val service = RecordingConfigurationService(enabled = false)

        service.markPushNotificationSetupSkippedIfDisabled(SERVER, "ada")

        assertEquals(listOf(Triple(SERVER, "ada", true)), service.storedSkips)
    }

    @Test
    fun `leaving the setup with push notifications enabled does not skip it`() = runTest {
        val service = RecordingConfigurationService(enabled = true)

        service.markPushNotificationSetupSkippedIfDisabled(SERVER, "ada")

        assertEquals(emptyList<Triple<String, String, Boolean>>(), service.storedSkips)
    }

    @Test
    fun `a successful upload of a new firebase token clears the skip of the token's user`() = runTest {
        mockkStatic(FirebaseMessaging::class)
        try {
            val firebaseMessaging = mockk<FirebaseMessaging>()
            every { firebaseMessaging.token } returns Tasks.forResult("firebase-token")
            every { FirebaseMessaging.getInstance() } returns firebaseMessaging
            val authToken = jwtOf("ada")
            val service = RecordingConfigurationService(enabled = true)
            val worker = UploadPushNotificationDeviceConfigurationWorker(
                appContext = ApplicationProvider.getApplicationContext(),
                params = mockk<WorkerParameters>(relaxed = true),
                notificationConfigurationService = service,
                notificationSettingsService = UploadingNotificationSettingsService,
                serverConfigurationService = object : ServerConfigurationService {
                    override val serverUrl: Flow<String> = flowOf(SERVER)
                    override suspend fun updateServerUrl(serverUrl: String) = Unit
                },
                accountService = object : AccountService {
                    override val authenticationData: Flow<AccountService.AuthenticationData> =
                        flowOf(AccountService.AuthenticationData.LoggedIn(authToken, "ada"))

                    override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true

                    override suspend fun logout() = Unit
                },
                appVersionProvider = object : AppVersionProvider {
                    override val appVersion: AppVersion = AppVersion.UNKNOWN
                }
            )

            assertEquals(ListenableWorker.Result.success(), worker.doWork())
            assertEquals(listOf(Triple(SERVER, "ada", false)), service.storedSkips)
        } finally {
            unmockkStatic(FirebaseMessaging::class)
        }
    }

    private object UnusedNotificationSettingsService : NotificationSettingsService {
        override suspend fun uploadPushNotificationDeviceConfigurationsToServer(
            serverUrl: String,
            authToken: String,
            firebaseToken: String,
            appVersion: NormalizedAppVersion
        ): NetworkResponse<SecretKey> = throw UnsupportedOperationException()

        override suspend fun unsubscribeFromNotifications(
            serverUrl: String,
            authToken: String,
            firebaseToken: String
        ): NetworkResponse<HttpStatusCode> = throw UnsupportedOperationException()
    }

    private object UploadingNotificationSettingsService : NotificationSettingsService {
        override suspend fun uploadPushNotificationDeviceConfigurationsToServer(
            serverUrl: String,
            authToken: String,
            firebaseToken: String,
            appVersion: NormalizedAppVersion
        ): NetworkResponse<SecretKey> = NetworkResponse.Response(SecretKeySpec(ByteArray(16), "AES"))

        override suspend fun unsubscribeFromNotifications(
            serverUrl: String,
            authToken: String,
            firebaseToken: String
        ): NetworkResponse<HttpStatusCode> = throw UnsupportedOperationException()
    }

    private class RecordingConfigurationService(enabled: Boolean) : PushNotificationConfigurationService {
        private val enabledFlow = MutableStateFlow(enabled)

        val storedSkips = mutableListOf<Triple<String, String, Boolean>>()

        override val firebaseToken: Flow<String?> = flowOf(null)

        override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> = enabledFlow

        override fun getIsPushNotificationSetupSkippedFlow(serverUrl: String, username: String): Flow<Boolean> =
            flowOf(false)

        override suspend fun setPushNotificationSetupSkipped(serverUrl: String, username: String, isSkipped: Boolean) {
            storedSkips += Triple(serverUrl, username, isSkipped)
        }

        override suspend fun updateArePushNotificationEnabled(
            newIsEnabled: Boolean,
            serverUrl: String,
            authToken: String
        ): PushNotificationUpdateResult = throw UnsupportedOperationException()

        override suspend fun getCurrentAESKey(): SecretKey? = null

        override suspend fun storeAESKey(key: SecretKey) = Unit

        override suspend fun deleteAESKey() = Unit

        override suspend fun storeFirebaseToken(token: String?) = Unit
    }
}
