package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list

import android.Manifest
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.EmptyListHint
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePicture
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationFilter
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPlainTextRenderer
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.inAppDeeplink
import de.tum.informatics.www1.artemis.native_app.feature.push.ui.PushNotificationSyncFailedDialog

internal const val TEST_TAG_NOTIFICATION_SETTINGS_BUTTON = "TEST_TAG_NOTIFICATION_SETTINGS_BUTTON"
internal const val TEST_TAG_PUSH_SETUP = "TEST_TAG_PUSH_SETUP"
internal const val TEST_TAG_PUSH_SETUP_REGISTER = "TEST_TAG_PUSH_SETUP_REGISTER"
internal const val TEST_TAG_PUSH_SETUP_SKIP = "TEST_TAG_PUSH_SETUP_SKIP"
internal const val TEST_TAG_PUSH_SETUP_PROGRESS = "TEST_TAG_PUSH_SETUP_PROGRESS"
internal const val TEST_TAG_NO_NOTIFICATIONS = "TEST_TAG_NO_NOTIFICATIONS"

internal fun testTagForFilter(filter: NotificationFilter) = "TEST_TAG_NOTIFICATION_FILTER_${filter.name}"

internal fun testTagForNotification(notificationId: Long) = "TEST_TAG_NOTIFICATION_$notificationId"

/**
 * The filters in the order the iOS app shows them.
 */
private val filters = listOf(NotificationFilter.GENERAL, NotificationFilter.COMMUNICATION)

@Composable
internal fun CourseNotificationListScreen(
    viewModel: CourseNotificationListViewModel,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDeeplink: (String) -> Unit
) {
    val notifications by viewModel.notifications.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val showPushNotificationSetup by viewModel.showPushNotificationSetup.collectAsState()
    val isRegistering by viewModel.isRegistering.collectAsState()
    val registrationFailed by viewModel.registrationFailed.collectAsState()

    val registerPushNotifications = rememberRegisterWithPermission(viewModel::registerPushNotifications)

    CourseNotificationListUi(
        notifications = notifications,
        filter = filter,
        showPushNotificationSetup = showPushNotificationSetup,
        isRegistering = isRegistering,
        registrationFailed = registrationFailed,
        onSelectFilter = viewModel::selectFilter,
        onRetry = viewModel::onRequestReload,
        onNavigateBack = onNavigateBack,
        onOpenSettings = onOpenSettings,
        onRegisterPushNotifications = registerPushNotifications,
        onSkipPushNotificationSetup = onNavigateBack,
        onDismissRegistrationFailed = viewModel::dismissRegistrationFailed,
        onOpenDeeplink = onOpenDeeplink,
        authorIcon = { author ->
            ProfilePicture(
                modifier = Modifier.size(50.dp),
                profilePictureData = ProfilePictureData.create(
                    userId = author.id,
                    username = author.name,
                    imageUrl = author.imageUrl
                )
            )
        }
    )
}

/**
 * Asks for the notification permission on Android 13 and later before registering, like the iOS setup does.
 * If the permission is denied, nothing is registered and the setup stays.
 */
@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun rememberRegisterWithPermission(register: () -> Unit): () -> Unit {
    val notificationPermissionState: PermissionState? = if (Build.VERSION.SDK_INT >= 33) {
        rememberPermissionState(permission = Manifest.permission.POST_NOTIFICATIONS)
    } else null

    var registerOnPermissionGranted: Boolean by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(registerOnPermissionGranted, notificationPermissionState?.status?.isGranted) {
        if (registerOnPermissionGranted && notificationPermissionState?.status?.isGranted == true) {
            registerOnPermissionGranted = false
            register()
        }
    }

    return {
        if (notificationPermissionState == null || notificationPermissionState.status.isGranted) {
            register()
        } else {
            registerOnPermissionGranted = true
            notificationPermissionState.launchPermissionRequest()
        }
    }
}

@Composable
internal fun CourseNotificationListUi(
    notifications: DataState<List<CourseNotificationDTO>>,
    filter: NotificationFilter,
    showPushNotificationSetup: Boolean,
    isRegistering: Boolean,
    registrationFailed: Boolean,
    onSelectFilter: (NotificationFilter) -> Unit,
    onRetry: () -> Unit,
    onNavigateBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onRegisterPushNotifications: () -> Unit,
    onSkipPushNotificationSetup: () -> Unit,
    onDismissRegistrationFailed: () -> Unit,
    onOpenDeeplink: (String) -> Unit,
    authorIcon: @Composable (CourseNotificationContent.Author) -> Unit
) {
    if (registrationFailed) {
        PushNotificationSyncFailedDialog(onDismissRequest = onDismissRegistrationFailed)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.notifications_title)) },
                navigationIcon = {
                    NavigationBackButton(onNavigateBack)
                },
                actions = {
                    IconButton(
                        modifier = Modifier.testTag(TEST_TAG_NOTIFICATION_SETTINGS_BUTTON),
                        onClick = onOpenSettings
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.settings)
                        )
                    }
                }
            )
        }
    ) { padding ->
        BasicDataStateUi(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
            dataState = notifications,
            enablePullToRefresh = false,
            onClickRetry = onRetry
        ) { shownNotifications ->
            val context = LocalContext.current
            val plainTextRenderer = remember(context) { NotificationPlainTextRenderer(context) }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (showPushNotificationSetup) {
                    item {
                        PushNotificationSetup(
                            isRegistering = isRegistering,
                            onRegister = onRegisterPushNotifications,
                            onSkip = onSkipPushNotificationSetup
                        )
                    }
                }

                item {
                    FilterBar(selectedFilter = filter, onSelectFilter = onSelectFilter)
                }

                items(shownNotifications, key = { it.notificationId }) { notification ->
                    val content = remember(notification) {
                        notification.toListContent(context, plainTextRenderer::toPlainText)
                    }
                    val deeplink = remember(notification) { notification.inAppDeeplink() }
                    if (content != null) {
                        NotificationRow(
                            modifier = Modifier.testTag(testTagForNotification(notification.notificationId)),
                            content = content,
                            onClick = deeplink?.let { link -> { onOpenDeeplink(link) } },
                            authorIcon = authorIcon
                        )
                    }
                }

                if (shownNotifications.isEmpty()) {
                    item {
                        EmptyListHint(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 32.dp)
                                .testTag(TEST_TAG_NO_NOTIFICATIONS),
                            hint = stringResource(R.string.no_notifications),
                            imageVector = filter.icon
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PushNotificationSetup(
    isRegistering: Boolean,
    onRegister: () -> Unit,
    onSkip: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(TEST_TAG_PUSH_SETUP),
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(
                modifier = Modifier.size(96.dp),
                imageVector = Icons.Outlined.NotificationsActive,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )

            Text(
                text = stringResource(
                    de.tum.informatics.www1.artemis.native_app.feature.push.R.string.push_notification_settings_receive_label
                ),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(
                    de.tum.informatics.www1.artemis.native_app.feature.push.R.string.push_notification_settings_receive_information
                ),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )

            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TEST_TAG_PUSH_SETUP_REGISTER),
                enabled = !isRegistering,
                onClick = onRegister
            ) {
                Text(stringResource(R.string.course_notification_list_push_setup_register))
            }

            OutlinedButton(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TEST_TAG_PUSH_SETUP_SKIP),
                enabled = !isRegistering,
                onClick = onSkip
            ) {
                Text(stringResource(R.string.course_notification_list_push_setup_skip))
            }

            if (isRegistering) {
                CircularProgressIndicator(modifier = Modifier.testTag(TEST_TAG_PUSH_SETUP_PROGRESS))
            }
        }
    }
}

@Composable
private fun FilterBar(
    selectedFilter: NotificationFilter,
    onSelectFilter: (NotificationFilter) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        filters.forEach { filter ->
            val isSelected = filter == selectedFilter
            FilterChip(
                modifier = Modifier.testTag(testTagForFilter(filter)),
                selected = isSelected,
                onClick = { onSelectFilter(filter) },
                label = { Text(text = filter.title) },
                leadingIcon = {
                    Icon(
                        imageVector = filter.icon,
                        contentDescription = null
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = filter.selectedContainerColor,
                    selectedLabelColor = filter.selectedContentColor,
                    selectedLeadingIconColor = filter.selectedContentColor
                )
            )
        }
    }
}

@Composable
private fun NotificationRow(
    modifier: Modifier,
    content: CourseNotificationContent,
    onClick: (() -> Unit)?,
    authorIcon: @Composable (CourseNotificationContent.Author) -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val author = content.author
            if (author != null) {
                authorIcon(author)
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = content.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )

                if (content.subtitle != null) {
                    Text(
                        text = content.subtitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                if (content.body != null) {
                    Text(
                        text = content.body,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

private val NotificationFilter.title: String
    @Composable
    get() = when (this) {
        NotificationFilter.GENERAL -> stringResource(R.string.general)
        NotificationFilter.COMMUNICATION -> stringResource(R.string.communication)
    }

private val NotificationFilter.icon: ImageVector
    get() = when (this) {
        NotificationFilter.GENERAL -> Icons.Outlined.Notifications
        NotificationFilter.COMMUNICATION -> Icons.Outlined.ChatBubbleOutline
    }

/**
 * The selected filters differ in colour like in the iOS app (general green, communication blue), with the
 * semantic colours of the theme.
 */
private val NotificationFilter.selectedContainerColor: Color
    @Composable
    get() = when (this) {
        NotificationFilter.GENERAL -> MaterialTheme.colorScheme.tertiaryContainer
        NotificationFilter.COMMUNICATION -> MaterialTheme.colorScheme.primaryContainer
    }

private val NotificationFilter.selectedContentColor: Color
    @Composable
    get() = when (this) {
        NotificationFilter.GENERAL -> MaterialTheme.colorScheme.onTertiaryContainer
        NotificationFilter.COMMUNICATION -> MaterialTheme.colorScheme.onPrimaryContainer
    }
