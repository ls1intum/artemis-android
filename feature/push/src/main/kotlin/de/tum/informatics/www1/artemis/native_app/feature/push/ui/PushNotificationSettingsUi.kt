package de.tum.informatics.www1.artemis.native_app.feature.push.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.PermissionState
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.google.accompanist.permissions.shouldShowRationale
import de.tum.informatics.www1.artemis.native_app.core.ui.Scaling
import de.tum.informatics.www1.artemis.native_app.core.ui.alert.TextAlertDialog
import de.tum.informatics.www1.artemis.native_app.core.ui.common.InfoMessageCard
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.linkTextColor
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.service.PushNotificationUpdateResult
import kotlinx.coroutines.Job
import org.koin.androidx.compose.koinViewModel

@Composable
fun PushNotificationSettingsUi(
    modifier: Modifier,
    viewModel: PushNotificationSettingsViewModel = koinViewModel()
) {
    val arePushNotificationEnabled by viewModel.arePushNotificationsEnabled.collectAsState()

    var updatePushNotificationEnabledJob: Job? by remember { mutableStateOf(null) }
    var failedUpdateResult: PushNotificationUpdateResult? by rememberSaveable { mutableStateOf(null) }
    var requestedIsEnabled: Boolean by rememberSaveable { mutableStateOf(false) }

    val updatePushNotificationEnabled = { isEnabled: Boolean ->
        requestedIsEnabled = isEnabled
        updatePushNotificationEnabledJob = viewModel
            .updatePushNotificationEnabled(isEnabled) { result ->
                updatePushNotificationEnabledJob = null

                if (result != PushNotificationUpdateResult.Successful) {
                    failedUpdateResult = result
                }
            }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        InfoMessageCard(
            modifier = Modifier.fillMaxWidth(),
            infoText = stringResource(id = R.string.push_notification_settings_explanation),
        )

        ReceivePushNotificationsSwitch(
            modifier = Modifier.fillMaxWidth(),
            isChecked = arePushNotificationEnabled,
            onCheckedChange = updatePushNotificationEnabled
        )

    }

    if (updatePushNotificationEnabledJob != null) {
        PushNotificationSyncChangesDialog {
            updatePushNotificationEnabledJob?.cancel()
            updatePushNotificationEnabledJob = null
        }
    }

    failedUpdateResult?.let { result ->
        PushNotificationSyncFailedDialog(
            result = result,
            onRetry = {
                failedUpdateResult = null
                updatePushNotificationEnabled(requestedIsEnabled)
            },
            onDismissRequest = { failedUpdateResult = null }
        )
    }
}

@OptIn(ExperimentalPermissionsApi::class)
@Composable
private fun ReceivePushNotificationsSwitch(
    modifier: Modifier,
    isChecked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    var enableOnPermissionGranted: Boolean by rememberSaveable { mutableStateOf(false) }
    var couldRequestPermissionAgain: Boolean by rememberSaveable { mutableStateOf(false) }
    var wasPermissionRefused: Boolean by rememberSaveable { mutableStateOf(false) }

    val notificationPermissionState: PermissionState? = if (Build.VERSION.SDK_INT >= 33) {
        rememberPermissionState(permission = Manifest.permission.POST_NOTIFICATIONS) { isGranted ->
            wasPermissionRefused = !isGranted
        }
    } else null
    val canShowNotifications = notificationPermissionState?.status?.isGranted ?: rememberAreNotificationsEnabled()

    // Effect that will automatically enable notifications once the permission has been granted
    LaunchedEffect(enableOnPermissionGranted, canShowNotifications) {
        if (enableOnPermissionGranted && canShowNotifications) {
            enableOnPermissionGranted = false
            onCheckedChange(true)
        }
    }

    // Android refuses the request without asking the user once the permission is denied permanently. Before and after
    // such a request it does not call for a rationale, which it does if the user has just denied the permission.
    val isPermissionBlocked = wasPermissionRefused &&
            !couldRequestPermissionAgain &&
            !canShowNotifications &&
            notificationPermissionState?.status?.shouldShowRationale != true

    if (isPermissionBlocked) {
        val context = LocalContext.current
        TextAlertDialog(
            title = stringResource(id = R.string.push_notification_settings_blocked_dialog_title),
            text = stringResource(id = R.string.push_notification_settings_blocked_dialog_message),
            confirmButtonText = stringResource(id = R.string.push_notification_settings_blocked_dialog_positive),
            dismissButtonText = stringResource(id = R.string.push_notification_settings_blocked_dialog_dismiss),
            onPressPositiveButton = {
                wasPermissionRefused = false
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            },
            onDismissRequest = {
                wasPermissionRefused = false
                enableOnPermissionGranted = false
            }
        )
    }

    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium
    ) {
        Column(
            modifier = modifier
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            var isInfoTextExpanded: Boolean by rememberSaveable { mutableStateOf(false) }
            var hasOverflow: Boolean by rememberSaveable { mutableStateOf(false) }

            Column {
                Text(
                    text = stringResource(id = R.string.push_notification_settings_receive_information),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = if (isInfoTextExpanded) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    onTextLayout = { result ->
                        hasOverflow = result.hasVisualOverflow
                    }
                )

                if (hasOverflow) {
                    Box(
                        Modifier.clickable { isInfoTextExpanded = true }
                    ) {
                        Text(
                            text = AnnotatedString(stringResource(id = R.string.push_notification_settings_receive_information_expand)),
                            style = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.linkTextColor)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    modifier = Modifier.weight(1f),
                    text = stringResource(id = R.string.push_notification_settings_receive_label),
                    style = MaterialTheme.typography.bodyLarge
                )

                Switch(
                    modifier = Modifier.scale(Scaling.SWITCH),
                    // Without the permission no notification is shown, even if they are enabled.
                    checked = isChecked && canShowNotifications,
                    onCheckedChange = { isChecked ->
                        // Handle the cases where we need to ask thew user for permission
                        if (isChecked) {
                            if (canShowNotifications) {
                                onCheckedChange(true)
                            } else {
                                // When the user grants the permission, automatically enable notifications
                                enableOnPermissionGranted = true

                                if (notificationPermissionState != null) {
                                    couldRequestPermissionAgain =
                                        notificationPermissionState.status.shouldShowRationale

                                    // Ask for the permission
                                    notificationPermissionState.launchPermissionRequest()
                                } else {
                                    // There is no permission to ask for, only the system settings can help
                                    wasPermissionRefused = true
                                }
                            }
                        } else onCheckedChange(false)
                    }
                )
            }
        }
    }
}

/**
 * For versions without a permission for notifications, where they can only be turned off in the system settings.
 */
@Composable
private fun rememberAreNotificationsEnabled(): Boolean {
    val context = LocalContext.current
    val notificationManager = remember(context) { NotificationManagerCompat.from(context) }
    var areNotificationsEnabled by remember { mutableStateOf(notificationManager.areNotificationsEnabled()) }

    // The user may have changed the system settings in the meantime
    LifecycleResumeEffect(notificationManager) {
        areNotificationsEnabled = notificationManager.areNotificationsEnabled()
        onPauseOrDispose { }
    }

    return areNotificationsEnabled
}

@Composable
fun PushNotificationSyncChangesDialog(onDismissRequest: () -> Unit) {
    TextAlertDialog(
        title = stringResource(id = R.string.push_notification_settings_sync_dialog_title),
        text = stringResource(id = R.string.push_notification_settings_sync_dialog_message),
        confirmButtonText = null,
        dismissButtonText = stringResource(id = R.string.push_notification_settings_sync_dialog_dismiss),
        onPressPositiveButton = { },
        onDismissRequest = onDismissRequest
    )
}

@Composable
fun PushNotificationSyncFailedDialog(
    result: PushNotificationUpdateResult,
    onRetry: () -> Unit,
    onDismissRequest: () -> Unit
) {
    TextAlertDialog(
        title = stringResource(id = R.string.push_notification_settings_sync_failed_dialog_title),
        text = stringResource(
            id = if (result == PushNotificationUpdateResult.DeviceNotRegistered) {
                R.string.push_notification_settings_device_not_registered_dialog_message
            } else {
                R.string.push_notification_settings_sync_failed_dialog_message
            }
        ),
        confirmButtonText = stringResource(id = R.string.push_notification_settings_try_again),
        dismissButtonText = stringResource(id = R.string.push_notification_settings_sync_failed_dialog_dismiss),
        onPressPositiveButton = onRetry,
        onDismissRequest = onDismissRequest
    )
}

@Composable
fun PushNotificationUnsavedChangesDialog(
    onDismissRequest: () -> Unit,
    onSaveChanges: () -> Unit
) {
    TextAlertDialog(
        title = stringResource(id = R.string.push_notification_settings_unsaved_changes_dialog_title),
        text = stringResource(id = R.string.push_notification_settings_unsaved_changes_dialog_message),
        confirmButtonText = stringResource(id = R.string.push_notification_settings_unsaved_changes_dialog_positive),
        dismissButtonText = stringResource(id = R.string.push_notification_settings_unsaved_changes_dialog_negative),
        onPressPositiveButton = onSaveChanges,
        onDismissRequest = onDismissRequest
    )
}