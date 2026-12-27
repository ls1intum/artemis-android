package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavController
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.EmptyListHint
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.R
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.openNotificationDeeplink
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.settings.CourseNotificationSettingsScreen
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePicture
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.profile_picture.ProfilePictureData
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationFilter
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.NotificationPlainTextRenderer
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import de.tum.informatics.www1.artemis.native_app.feature.push.ui.PushNotificationSyncFailedDialog
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

internal const val TEST_TAG_NOTIFICATION_SETTINGS_BUTTON = "TEST_TAG_NOTIFICATION_SETTINGS_BUTTON"
internal const val TEST_TAG_NOTIFICATION_CLOSE_BUTTON = "TEST_TAG_NOTIFICATION_CLOSE_BUTTON"
internal const val TEST_TAG_PUSH_SETUP = "TEST_TAG_PUSH_SETUP"
internal const val TEST_TAG_PUSH_SETUP_REGISTER = "TEST_TAG_PUSH_SETUP_REGISTER"
internal const val TEST_TAG_PUSH_SETUP_SKIP = "TEST_TAG_PUSH_SETUP_SKIP"
internal const val TEST_TAG_PUSH_SETUP_PROGRESS = "TEST_TAG_PUSH_SETUP_PROGRESS"
internal const val TEST_TAG_NO_NOTIFICATIONS = "TEST_TAG_NO_NOTIFICATIONS"

internal fun testTagForFilter(filter: NotificationFilter) = "TEST_TAG_NOTIFICATION_FILTER_${filter.name}"

internal fun testTagForNotification(notificationId: Long) = "TEST_TAG_NOTIFICATION_$notificationId"

private const val LIST_STATE_KEY = "list"
private const val SETTINGS_STATE_KEY = "settings"

/**
 * The filters in the order the iOS app shows them.
 */
private val filters = listOf(NotificationFilter.GENERAL, NotificationFilter.COMMUNICATION)

/**
 * The latest notifications of a course in a sheet, like the iOS app shows them behind the bell of a course.
 * The gear opens the notification settings of the course inside the sheet. Tapping a notification closes the sheet
 * and opens its target.
 */
@Composable
fun CourseNotificationListSheet(
    courseId: Long,
    navController: NavController,
    onDismissRequest: () -> Unit
) {
    CourseNotificationModalSheet(
        onDismissRequest = onDismissRequest,
        onOpenDeeplink = { deeplink -> navController.openNotificationDeeplink(courseId, deeplink) }
    ) { onClose, onOpenDeeplink ->
        CourseNotificationSheetContent(
            // The sheet starts below the status bar, so the top bars in it need no space for it.
            modifier = Modifier.consumeWindowInsets(WindowInsets.statusBars),
            courseId = courseId,
            onClose = onClose,
            onOpenDeeplink = onOpenDeeplink
        )
    }
}

/**
 * The modal sheet around [content]. The ViewModels created in it live as long as the sheet is shown, and only the
 * first tapped target is opened, since the sheet is closed at the same time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CourseNotificationModalSheet(
    onDismissRequest: () -> Unit,
    onOpenDeeplink: (String) -> Unit,
    content: @Composable (onClose: () -> Unit, onOpenDeeplink: (String) -> Unit) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close: () -> Unit = {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismissRequest() }
    }
    var hasOpenedTarget by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        // Back first leaves the settings, see CourseNotificationSheetContent.
        properties = ModalBottomSheetProperties(shouldDismissOnBackPress = false)
    ) {
        CompositionLocalProvider(LocalViewModelStoreOwner provides rememberSheetViewModelStoreOwner()) {
            content(close) { deeplink ->
                if (!hasOpenedTarget) {
                    hasOpenedTarget = true
                    onDismissRequest()
                    onOpenDeeplink(deeplink)
                }
            }
        }
    }
}

/**
 * The ViewModels of the sheet live as long as the sheet is shown, so every opening loads the latest notifications
 * with the default filter, like a newly presented sheet on iOS.
 */
@Composable
private fun rememberSheetViewModelStoreOwner(): ViewModelStoreOwner {
    val owner = remember {
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }
    }
    DisposableEffect(owner) {
        onDispose { owner.viewModelStore.clear() }
    }
    return owner
}

/**
 * The list, or the notification settings of the course that the gear opens, like the navigation stack of the iOS
 * sheet. Back leaves the settings first and closes the sheet on the list.
 */
@Composable
internal fun CourseNotificationSheetContent(
    modifier: Modifier,
    courseId: Long,
    onClose: () -> Unit,
    onOpenDeeplink: (String) -> Unit,
    settingsContent: @Composable (onNavigateBack: () -> Unit) -> Unit = { onNavigateBack ->
        CourseNotificationSettingsScreen(
            viewModel = koinViewModel { parametersOf(courseId) },
            onNavigateBack = onNavigateBack
        )
    },
    listContent: @Composable (onOpenSettings: () -> Unit) -> Unit = { onOpenSettings ->
        CourseNotificationList(
            viewModel = koinViewModel { parametersOf(courseId) },
            onClose = onClose,
            onOpenSettings = onOpenSettings,
            onOpenDeeplink = onOpenDeeplink
        )
    }
) {
    var showSettings by rememberSaveable { mutableStateOf(false) }
    // Keeps the scroll position of the list while the settings are shown.
    val saveableStateHolder = rememberSaveableStateHolder()

    BackHandler {
        if (showSettings) showSettings = false else onClose()
    }

    Box(modifier = modifier) {
        if (showSettings) {
            saveableStateHolder.SaveableStateProvider(SETTINGS_STATE_KEY) {
                settingsContent { showSettings = false }
            }
        } else {
            saveableStateHolder.SaveableStateProvider(LIST_STATE_KEY) {
                listContent { showSettings = true }
            }
        }
    }
}

@Composable
private fun CourseNotificationList(
    viewModel: CourseNotificationListViewModel,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDeeplink: (String) -> Unit
) {
    val notifications by viewModel.notifications.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val showPushNotificationSetup by viewModel.showPushNotificationSetup.collectAsState()
    val isRegistering by viewModel.isRegistering.collectAsState()
    val failedRegistration by viewModel.failedRegistration.collectAsState()

    val registerPushNotifications = rememberRegisterWithPermission(viewModel::registerPushNotifications)

    CourseNotificationListUi(
        notifications = notifications,
        filter = filter,
        showPushNotificationSetup = showPushNotificationSetup,
        isRegistering = isRegistering,
        failedRegistration = failedRegistration,
        onSelectFilter = viewModel::selectFilter,
        onRetry = viewModel::onRequestReload,
        onClose = onClose,
        onOpenSettings = onOpenSettings,
        onRegisterPushNotifications = registerPushNotifications,
        // Like the iOS setup in this list, skipping also closes the list.
        onSkipPushNotificationSetup = { viewModel.skipPushNotificationSetup(onDone = onClose) },
        onDismissRegistrationFailed = viewModel::dismissRegistrationFailed,
        onOpenDeeplink = onOpenDeeplink,
        authorIcon = { author -> AuthorPicture(author) }
    )
}

/**
 * The profile picture if there is one, otherwise the initials, like the iOS app.
 */
@Composable
private fun AuthorPicture(author: CourseNotificationContent.Author) {
    val name = author.name?.takeIf { it.isNotBlank() }
    val initials = ProfilePictureData.InitialsPlaceholder(author.id ?: 0L, name ?: "?")
    ProfilePicture(
        modifier = Modifier.size(50.dp),
        profilePictureData = if (author.imageUrl != null) {
            ProfilePictureData.Image(author.imageUrl, initials)
        } else {
            initials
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CourseNotificationListUi(
    notifications: DataState<List<CourseNotificationDTO>>,
    filter: NotificationFilter,
    showPushNotificationSetup: Boolean,
    isRegistering: Boolean,
    failedRegistration: PushNotificationUpdateResult?,
    onSelectFilter: (NotificationFilter) -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    onOpenSettings: () -> Unit,
    onRegisterPushNotifications: () -> Unit,
    onSkipPushNotificationSetup: () -> Unit,
    onDismissRegistrationFailed: () -> Unit,
    onOpenDeeplink: (String) -> Unit,
    authorIcon: @Composable (CourseNotificationContent.Author) -> Unit
) {
    if (failedRegistration != null) {
        PushNotificationSyncFailedDialog(
            result = failedRegistration,
            onRetry = {
                onDismissRegistrationFailed()
                onRegisterPushNotifications()
            },
            onDismissRequest = onDismissRegistrationFailed
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.notifications_title)) },
                navigationIcon = {
                    IconButton(
                        modifier = Modifier.testTag(TEST_TAG_NOTIFICATION_SETTINGS_BUTTON),
                        onClick = onOpenSettings
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.settings)
                        )
                    }
                },
                actions = {
                    IconButton(
                        modifier = Modifier.testTag(TEST_TAG_NOTIFICATION_CLOSE_BUTTON),
                        onClick = onClose
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.course_notification_list_close)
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
                    if (content != null) {
                        val deeplink = content.deeplink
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
                            hint = stringResource(R.string.course_notification_list_no_notifications),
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
            val illustration = painterResource(R.drawable.course_notification_push_setup_illustration)
            Image(
                // 80 % of the width like on iOS, with the height of the illustration's aspect ratio.
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .aspectRatio(illustration.intrinsicSize.width / illustration.intrinsicSize.height),
                painter = illustration,
                contentDescription = null
            )

            Text(
                text = stringResource(
                    de.tum.informatics.www1.artemis.native_app.feature.push.R.string.push_notification_settings_receive_label
                ),
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )

            Text(
                text = stringResource(R.string.course_notification_list_push_setup_information),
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
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        filters.forEach { filter ->
            FilterChip(
                modifier = Modifier.testTag(testTagForFilter(filter)),
                selected = filter == selectedFilter,
                onClick = { onSelectFilter(filter) },
                label = { Text(text = filter.title) },
                leadingIcon = {
                    Icon(
                        imageVector = filter.icon,
                        contentDescription = null
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = filter.selectedColor(isDark),
                    selectedLabelColor = Color.White,
                    selectedLeadingIconColor = Color.White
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
 * The system green and blue the iOS app uses for the selected filter, in their light and dark variants.
 */
private fun NotificationFilter.selectedColor(isDark: Boolean): Color = when (this) {
    NotificationFilter.GENERAL -> if (isDark) Color(0xFF30D158) else Color(0xFF34C759)
    NotificationFilter.COMMUNICATION -> if (isDark) Color(0xFF0A84FF) else Color(0xFF007AFF)
}
