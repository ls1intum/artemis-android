package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.CourseNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.NotificationChannel
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.NotificationSettings
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.NotificationSettingsInfo
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.CourseNotificationSettingsService
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.settings.CourseNotificationSettingsViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationSettingsViewModelTest {

    @Test
    fun `types this version does not know are not shown`() = runTest {
        val viewModel = CourseNotificationSettingsViewModel(
            courseId = 1,
            courseNotificationSettingsService = FakeSettingsService,
            networkStatusProvider = object : NetworkStatusProvider {
                override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
                    flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            coroutineContext = UnconfinedTestDispatcher(testScheduler)
        )
        advanceUntilIdle()

        assertEquals(
            listOf(CourseNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION),
            viewModel.currentSettings.value.map { (type, _) -> type }
        )
    }

    private object FakeSettingsService : CourseNotificationSettingsService {
        private val push = mapOf(NotificationChannel.PUSH to true)

        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> =
            flowOf(ArtemisContextImpl.LoggedIn("https://artemis.example", "token", "ada"))

        override suspend fun getNotificationSettingsInfo() = NetworkResponse.Response(
            NotificationSettingsInfo(
                notificationTypes = mapOf(
                    "30" to CourseNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION,
                    "98" to CourseNotificationType.UNKNOWN
                ),
                channels = listOf(NotificationChannel.PUSH),
                presets = emptyList()
            )
        )

        // 98 has a name that the app does not know, 99 has no name at all
        override suspend fun getNotificationSettings(courseId: Long) = NetworkResponse.Response(
            NotificationSettings(selectedPreset = 0, notificationTypeChannels = mapOf("30" to push, "98" to push, "99" to push))
        )

        override suspend fun updateSetting(courseId: Long, setting: NotificationSettings) = NetworkResponse.Response(Unit)

        override suspend fun selectPreset(courseId: Long, presetId: Int) = NetworkResponse.Response(Unit)
    }
}
