package de.tum.informatics.www1.artemis.native_app.feature.push.service

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.AppVersionProvider
import de.tum.informatics.www1.artemis.native_app.core.common.app_version.NormalizedAppVersion
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.PushNotificationConfigurationServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.nextPushNotificationSetupSkipped
import de.tum.informatics.www1.artemis.native_app.feature.push.service.network.NotificationSettingsService
import io.ktor.http.HttpStatusCode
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import javax.crypto.SecretKey

/**
 * The push notification setup counts as skipped like in the iOS app: skipping stores it, enabling push notifications
 * clears it, and turning them off afterwards keeps it cleared.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PushNotificationSetupSkippedTest {

    @Test
    fun `enabling push notifications clears the skip`() {
        assertFalse(nextPushNotificationSetupSkipped(stored = true, previousEnabled = false, newEnabled = true))
        assertFalse(nextPushNotificationSetupSkipped(stored = null, previousEnabled = false, newEnabled = true))
    }

    @Test
    fun `turning push notifications off keeps a stored value`() {
        assertFalse(nextPushNotificationSetupSkipped(stored = false, previousEnabled = true, newEnabled = false))
        assertTrue(nextPushNotificationSetupSkipped(stored = true, previousEnabled = false, newEnabled = false))
    }

    @Test
    fun `without a stored value the earlier state decides once`() {
        // Enabled before this flag existed: turning them off does not count as skipping the setup.
        assertFalse(nextPushNotificationSetupSkipped(stored = null, previousEnabled = true, newEnabled = false))
        // Never enabled: the setup stays skipped.
        assertTrue(nextPushNotificationSetupSkipped(stored = null, previousEnabled = false, newEnabled = false))
    }

    @Test
    fun `the stored skip is read per server and falls back to the enabled state`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        seedStore(context) { data ->
            data[booleanPreferencesKey("push_enabled_https://enabled.example")] = true
            data[booleanPreferencesKey("push_enabled_https://stored.example")] = false
            data[booleanPreferencesKey("push_setup_skipped_https://stored.example")] = false
        }
        val service = PushNotificationConfigurationServiceImpl(
            context = context,
            notificationSettingsService = UnusedNotificationSettingsService,
            appVersionProvider = object : AppVersionProvider {
                override val appVersion: AppVersion = AppVersion.UNKNOWN
            }
        )

        // Without a stored skip, enabled push notifications mean the setup was done, else it counts as skipped.
        assertFalse(service.getIsPushNotificationSetupSkippedFlow("https://enabled.example").first())
        assertTrue(service.getIsPushNotificationSetupSkippedFlow("https://new.example").first())
        // A stored value wins over the enabled state.
        assertFalse(service.getIsPushNotificationSetupSkippedFlow("https://stored.example").first())

        service.setPushNotificationSetupSkipped("https://enabled.example")

        assertTrue(service.getIsPushNotificationSetupSkippedFlow("https://enabled.example").first())
        assertFalse(service.getIsPushNotificationSetupSkippedFlow("https://stored.example").first())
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
    fun `leaving the setup with push notifications disabled skips it`() = runTest {
        val service = RecordingConfigurationService(enabled = false)

        service.markPushNotificationSetupSkippedIfDisabled("https://a.example")

        assertEquals(listOf("https://a.example"), service.skippedServers)
    }

    @Test
    fun `leaving the setup with push notifications enabled does not skip it`() = runTest {
        val service = RecordingConfigurationService(enabled = true)

        service.markPushNotificationSetupSkippedIfDisabled("https://a.example")

        assertEquals(emptyList<String>(), service.skippedServers)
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

    private class RecordingConfigurationService(enabled: Boolean) : PushNotificationConfigurationService {
        private val enabledFlow = MutableStateFlow(enabled)

        val skippedServers = mutableListOf<String>()

        override val firebaseToken: Flow<String?> = flowOf(null)

        override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> = enabledFlow

        override fun getIsPushNotificationSetupSkippedFlow(serverUrl: String): Flow<Boolean> = flowOf(false)

        override suspend fun setPushNotificationSetupSkipped(serverUrl: String) {
            skippedServers += serverUrl
        }

        override suspend fun updateArePushNotificationEnabled(
            newIsEnabled: Boolean,
            serverUrl: String,
            authToken: String
        ): Boolean = throw UnsupportedOperationException()

        override suspend fun getCurrentAESKey(): SecretKey? = null

        override suspend fun storeAESKey(key: SecretKey) = Unit

        override suspend fun storeFirebaseToken(token: String?) = Unit
    }
}
