package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.DataStatus

@Composable
internal fun ConversationDataStatusButton(
    dataStatus: DataStatus,
    onRequestSoftReload: () -> Unit
) {
    IconButton(onClick = onRequestSoftReload) {
        Icon(
            imageVector = when (dataStatus) {
                DataStatus.Loading -> Icons.Default.CloudSync
                DataStatus.Outdated -> Icons.Default.SyncProblem
                DataStatus.UpToDate -> Icons.Default.CloudDone
            },
            tint = MaterialTheme.colorScheme.primary,
            contentDescription = stringResource(
                id = when (dataStatus) {
                    DataStatus.Loading -> R.string.conversation_connection_loading
                    DataStatus.Outdated -> R.string.conversation_connection_outdated
                    DataStatus.UpToDate -> R.string.conversation_connection_up_to_date
                }
            )
        )
    }
}