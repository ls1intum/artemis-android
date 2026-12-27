package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.CourseNotificationListService
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list.CourseNotificationListViewModel
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationFilter
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import javax.crypto.SecretKey

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationListViewModelTest {

    private val serverUrl = MutableStateFlow("https://artemis.example")
    private val enabledServers = MutableStateFlow(emptySet<String>())
    /**
     * Server and user of every stored skip; a user without one counts as skipped, like on iOS.
     */
    private val storedSkips = MutableStateFlow(emptyMap<Pair<String, String>, Boolean>())
    private val authenticationData = MutableStateFlow<AccountService.AuthenticationData>(
        AccountService.AuthenticationData.LoggedIn("token", "ada")
    )

    private fun TestScope.createViewModel(
        response: NetworkResponse<List<CourseNotificationDTO>>
    ): CourseNotificationListViewModel = CourseNotificationListViewModel(
        courseId = CourseNotificationFixtures.COURSE_ID,
        courseNotificationListService = FakeListService(response),
        networkStatusProvider = object : NetworkStatusProvider {
            override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
                flowOf(NetworkStatusProvider.NetworkStatus.Internet)
        },
        serverConfigurationService = object : ServerConfigurationService {
            override val serverUrl: Flow<String> = this@CourseNotificationListViewModelTest.serverUrl
            override suspend fun updateServerUrl(serverUrl: String) = Unit
        },
        accountService = object : AccountService {
            override val authenticationData: Flow<AccountService.AuthenticationData> =
                this@CourseNotificationListViewModelTest.authenticationData

            override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true

            override suspend fun logout() = Unit
        },
        pushNotificationConfigurationService = pushConfiguration,
        coroutineContext = UnconfinedTestDispatcher(testScheduler)
    )

    private val pushConfiguration = FakePushConfiguration(enabledServers, storedSkips)

    private val page = CourseNotificationFixtures.decode(CourseNotificationFixtures.artemis10Page)

    @Test
    fun `communication is the default filter`() = runTest {
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()

        assertEquals(NotificationFilter.COMMUNICATION, viewModel.filter.value)
        assertEquals(listOf(501L), viewModel.shownIds())
    }

    @Test
    fun `the general filter shows the general notifications`() = runTest {
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()

        viewModel.selectFilter(NotificationFilter.GENERAL)
        advanceUntilIdle()

        assertEquals(listOf(502L), viewModel.shownIds())
    }

    @Test
    fun `notifications this version cannot display are left out, so the list can be empty`() = runTest {
        val iris = page[2]
        val unknownGeneral = CourseNotificationFixtures.notification(
            notificationId = 9,
            type = "atlasCompetencyUpdateNotification",
            category = "GENERAL"
        )
        val viewModel = createViewModel(NetworkResponse.Response(listOf(iris, unknownGeneral)))
        advanceUntilIdle()

        assertEquals(emptyList<Long>(), viewModel.shownIds())
        viewModel.selectFilter(NotificationFilter.GENERAL)
        advanceUntilIdle()
        assertEquals(emptyList<Long>(), viewModel.shownIds())
    }

    @Test
    fun `a failed request is shown as failure`() = runTest {
        val viewModel = createViewModel(NetworkResponse.Failure(IOException("offline")))
        advanceUntilIdle()

        assertTrue(viewModel.notifications.value is DataState.Failure)
    }

    @Test
    fun `the push setup is offered per server and user`() = runTest {
        storedSkips.value = mapOf(("https://artemis.example" to "ada") to false)
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()
        assertFalse(viewModel.showPushNotificationSetup.value)

        // A second user on the same server has no stored value and sees the setup again.
        authenticationData.value = AccountService.AuthenticationData.LoggedIn("token", "alan")
        advanceUntilIdle()
        assertTrue(viewModel.showPushNotificationSetup.value)

        viewModel.skipPushNotificationSetup(onDone = {})
        advanceUntilIdle()

        assertEquals(
            mapOf(("https://artemis.example" to "ada") to false, ("https://artemis.example" to "alan") to true),
            storedSkips.value
        )
        authenticationData.value = AccountService.AuthenticationData.LoggedIn("token", "ada")
        advanceUntilIdle()
        assertFalse(viewModel.showPushNotificationSetup.value)
    }

    @Test
    fun `skipping stores the skip for the current user and then closes`() = runTest {
        storedSkips.value = mapOf(("https://artemis.example" to "ada") to false)
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()

        var closed = false
        viewModel.skipPushNotificationSetup(onDone = { closed = true })
        advanceUntilIdle()

        assertEquals(mapOf(("https://artemis.example" to "ada") to true), storedSkips.value)
        assertTrue(viewModel.showPushNotificationSetup.value)
        assertTrue(closed)
    }

    @Test
    fun `without a logged in user the setup is not offered and skipping stores nothing`() = runTest {
        authenticationData.value = AccountService.AuthenticationData.NotLoggedIn
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()
        assertFalse(viewModel.showPushNotificationSetup.value)

        var closed = false
        viewModel.skipPushNotificationSetup(onDone = { closed = true })
        advanceUntilIdle()

        assertEquals(emptyMap<Pair<String, String>, Boolean>(), storedSkips.value)
        assertTrue(closed)
    }

    @Test
    fun `an empty page shows the empty state, not a failure`() = runTest {
        val empty = CourseNotificationFixtures.decode("""{"pageNumber":0,"pageSize":20}""")
        val viewModel = createViewModel(NetworkResponse.Response(empty))
        advanceUntilIdle()

        assertEquals(emptyList<Long>(), viewModel.shownIds())
    }

    @Test
    fun `registering enables push notifications for the current server and hides the setup`() = runTest {
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()

        viewModel.registerPushNotifications()
        advanceUntilIdle()
        assertTrue(viewModel.isRegistering.value)
        assertEquals(listOf("https://artemis.example" to "token"), pushConfiguration.registrations)

        pushConfiguration.registrationResult.complete(PushNotificationUpdateResult.Successful)
        advanceUntilIdle()

        assertFalse(viewModel.isRegistering.value)
        assertNull(viewModel.failedRegistration.value)
        assertFalse(viewModel.showPushNotificationSetup.value)
    }

    @Test
    fun `a failed registration is reported until dismissed and the setup stays`() = runTest {
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()

        viewModel.registerPushNotifications()
        pushConfiguration.registrationResult.complete(PushNotificationUpdateResult.DeviceNotRegistered)
        advanceUntilIdle()

        assertFalse(viewModel.isRegistering.value)
        assertEquals(PushNotificationUpdateResult.DeviceNotRegistered, viewModel.failedRegistration.value)
        assertTrue(viewModel.showPushNotificationSetup.value)

        viewModel.dismissRegistrationFailed()
        assertNull(viewModel.failedRegistration.value)
    }

    @Test
    fun `registering again while registering is ignored`() = runTest {
        val viewModel = createViewModel(NetworkResponse.Response(page))
        advanceUntilIdle()

        viewModel.registerPushNotifications()
        viewModel.registerPushNotifications()
        advanceUntilIdle()

        assertEquals(1, pushConfiguration.registrations.size)
        pushConfiguration.registrationResult.complete(PushNotificationUpdateResult.Successful)
        advanceUntilIdle()
    }

    private fun CourseNotificationListViewModel.shownIds(): List<Long> =
        (notifications.value as DataState.Success).data.map { it.notificationId }

    private class FakeListService(
        private val response: NetworkResponse<List<CourseNotificationDTO>>
    ) : CourseNotificationListService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> =
            flowOf(ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "student"))

        override suspend fun getCourseNotifications(courseId: Long) = response
    }

    private class FakePushConfiguration(
        private val enabledServers: MutableStateFlow<Set<String>>,
        private val storedSkips: MutableStateFlow<Map<Pair<String, String>, Boolean>>
    ) : PushNotificationConfigurationService {

        val registrations = mutableListOf<Pair<String, String>>()

        /**
         * Completes the pending registration with the given result.
         */
        val registrationResult = CompletableDeferred<PushNotificationUpdateResult>()

        override val firebaseToken: Flow<String?> = flowOf(null)

        override fun getArePushNotificationsEnabledFlow(serverUrl: String): Flow<Boolean> =
            enabledServers.map { serverUrl in it }

        override fun getIsPushNotificationSetupSkippedFlow(serverUrl: String, username: String): Flow<Boolean> =
            storedSkips.map { it[serverUrl to username] ?: true }

        override suspend fun setPushNotificationSetupSkipped(serverUrl: String, username: String, isSkipped: Boolean) {
            storedSkips.value += (serverUrl to username) to isSkipped
        }

        override suspend fun updateArePushNotificationEnabled(
            newIsEnabled: Boolean,
            serverUrl: String,
            authToken: String
        ): PushNotificationUpdateResult {
            assertTrue(newIsEnabled)
            registrations += serverUrl to authToken
            val result = registrationResult.await()
            if (result == PushNotificationUpdateResult.Successful) {
                enabledServers.value += serverUrl
                storedSkips.value += (serverUrl to "ada") to false
            }
            return result
        }

        override suspend fun getCurrentAESKey(): SecretKey? = null

        override suspend fun storeAESKey(key: SecretKey) = Unit

        override suspend fun deleteAESKey() = Unit

        override suspend fun storeFirebaseToken(token: String?) = Unit
    }
}
