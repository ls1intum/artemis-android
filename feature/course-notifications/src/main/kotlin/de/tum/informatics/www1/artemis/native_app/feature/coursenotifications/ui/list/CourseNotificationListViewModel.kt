package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.performAutoReloadingNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.ReloadableViewModel
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.CourseNotificationListService
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationCategory
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationFilter
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.UnknownNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationConfigurationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * Shows the latest notifications of a course, like the iOS app: no paging and no marking as seen.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CourseNotificationListViewModel(
    val courseId: Long,
    courseNotificationListService: CourseNotificationListService,
    networkStatusProvider: NetworkStatusProvider,
    private val serverConfigurationService: ServerConfigurationService,
    private val accountService: AccountService,
    private val pushNotificationConfigurationService: PushNotificationConfigurationService,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ReloadableViewModel() {

    private val _filter = MutableStateFlow(NotificationFilter.COMMUNICATION)
    val filter: StateFlow<NotificationFilter> = _filter.asStateFlow()

    private val loadedNotifications: StateFlow<DataState<List<CourseNotificationDTO>>> =
        courseNotificationListService
            .performAutoReloadingNetworkCall(networkStatusProvider, requestReload) {
                getCourseNotifications(courseId)
            }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    /**
     * The notifications of the selected filter that this version can display.
     */
    val notifications: StateFlow<DataState<List<CourseNotificationDTO>>> =
        combine(loadedNotifications, _filter) { state, filter ->
            state.bind { notifications ->
                notifications.filter { it.matches(filter) && it.notificationType != UnknownNotificationType }
            }
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    /**
     * The push notification setup is offered while the current user skipped it on the current server, like in the
     * iOS app. Without a logged in user it is not offered.
     */
    val showPushNotificationSetup: StateFlow<Boolean> =
        combine(serverConfigurationService.serverUrl, accountService.authenticationData, ::Pair)
            .flatMapLatest { (serverUrl, authenticationData) ->
                if (authenticationData is AccountService.AuthenticationData.LoggedIn) {
                    pushNotificationConfigurationService.getIsPushNotificationSetupSkippedFlow(
                        serverUrl,
                        authenticationData.username
                    )
                } else {
                    flowOf(false)
                }
            }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    private val _isRegistering = MutableStateFlow(false)

    /**
     * Push notifications are being registered from the setup at the top of the list.
     */
    val isRegistering: StateFlow<Boolean> = _isRegistering.asStateFlow()

    private val _failedRegistration = MutableStateFlow<PushNotificationUpdateResult?>(null)

    /**
     * Why the last registration failed, until the user dismisses it.
     */
    val failedRegistration: StateFlow<PushNotificationUpdateResult?> = _failedRegistration.asStateFlow()

    fun selectFilter(filter: NotificationFilter) {
        _filter.value = filter
    }

    /**
     * Enables push notifications for the current server, like the register button of the iOS setup.
     * Once they are enabled, the setup is no longer offered. A call while registering is ignored.
     */
    fun registerPushNotifications() {
        if (!_isRegistering.compareAndSet(expect = false, update = true)) return

        viewModelScope.launch(coroutineContext) {
            try {
                val result = pushNotificationConfigurationService.updateArePushNotificationEnabled(
                    newIsEnabled = true,
                    serverUrl = serverConfigurationService.serverUrl.first(),
                    authToken = accountService.authToken.first()
                )
                if (result != PushNotificationUpdateResult.Successful) {
                    _failedRegistration.value = result
                }
            } finally {
                _isRegistering.value = false
            }
        }
    }

    /**
     * Stores that the current user skipped the setup, so it is offered again the next time, like the iOS app does.
     */
    fun skipPushNotificationSetup(onDone: () -> Unit) {
        viewModelScope.launch(coroutineContext) {
            val authenticationData = accountService.authenticationData.first()
            if (authenticationData is AccountService.AuthenticationData.LoggedIn) {
                pushNotificationConfigurationService.setPushNotificationSetupSkipped(
                    serverUrl = serverConfigurationService.serverUrl.first(),
                    username = authenticationData.username,
                    isSkipped = true
                )
            }
            onDone()
        }
    }

    fun dismissRegistrationFailed() {
        _failedRegistration.value = null
    }

    private fun CourseNotificationDTO.matches(filter: NotificationFilter): Boolean = when (filter) {
        NotificationFilter.GENERAL -> category == NotificationCategory.GENERAL
        NotificationFilter.COMMUNICATION -> category == NotificationCategory.COMMUNICATION
    }
}
