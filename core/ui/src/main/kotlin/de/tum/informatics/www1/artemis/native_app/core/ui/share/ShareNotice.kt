package de.tum.informatics.www1.artemis.native_app.core.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState

const val TEST_TAG_PRIVATE_SHARE_DIALOG = "TEST_TAG_PRIVATE_SHARE_DIALOG"
const val TEST_TAG_COPYRIGHT_SHARE_DIALOG = "TEST_TAG_COPYRIGHT_SHARE_DIALOG"
const val TEST_TAG_COPYRIGHT_SHARE_CHECKBOX = "TEST_TAG_COPYRIGHT_SHARE_CHECKBOX"

/**
 * What the user has to confirm before something is shared out of the app.
 */
enum class ShareNotice {
    NONE,

    /** The content is from a conversation that only its members can see. */
    PRIVATE_CONVERSATION,

    /** The content is course material, for example a file of a lecture or an FAQ. */
    COPYRIGHT
}

/**
 * The notice for the files that are linked in the markdown of the current surroundings.
 */
val LocalShareNotice = compositionLocalOf { ShareNotice.NONE }

/**
 * The notice for the file at [url], which the markdown of the current surroundings links or shows.
 */
@Composable
internal fun shareNoticeOfLinkedFile(url: String): ShareNotice {
    val artemisContext by LocalArtemisContextProvider.current.collectArtemisContextAsState()
    return shareNoticeOfLinkedFile(url, artemisContext.serverUrl, LocalShareNotice.current)
}

/**
 * A file that is not known as one of the server gets the notice of its [surroundings].
 */
internal fun shareNoticeOfLinkedFile(url: String, serverUrl: String, surroundings: ShareNotice): ShareNotice =
    ServerFile.of(url, serverUrl)?.shareNotice(surroundings) ?: surroundings

private class PendingShare(
    val notice: ShareNotice,
    val share: () -> Unit
)

/**
 * Returns a function that runs a share after the user confirmed its notice, at once for [ShareNotice.NONE]. Every
 * share asks again. Call it outside of surfaces that dismiss themselves before the share runs, such as bottom sheets
 * and menus, and outside of lazy list items, which are disposed when they scroll out, so that the dialog stays. An
 * open dialog is dropped when [key] changes.
 */
@Composable
fun rememberShareWithNotice(key: Any?): (notice: ShareNotice, share: () -> Unit) -> Unit {
    var pendingShare: PendingShare? by remember(key) { mutableStateOf(null) }

    pendingShare?.let { pending ->
        ShareNoticeDialog(
            notice = pending.notice,
            onConfirm = {
                pendingShare = null
                pending.share()
            },
            onDismiss = { pendingShare = null }
        )
    }

    return remember(key) {
        { notice, share ->
            if (notice == ShareNotice.NONE) share() else pendingShare = PendingShare(notice, share)
        }
    }
}

@Composable
private fun ShareNoticeDialog(
    notice: ShareNotice,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val isCopyright = notice == ShareNotice.COPYRIGHT
    var hasPermission by remember { mutableStateOf(false) }

    AlertDialog(
        modifier = Modifier.testTag(if (isCopyright) TEST_TAG_COPYRIGHT_SHARE_DIALOG else TEST_TAG_PRIVATE_SHARE_DIALOG),
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(if (isCopyright) R.string.copyright_share_dialog_title else R.string.private_share_dialog_title))
        },
        text = {
            if (isCopyright) {
                CopyrightNotice(hasPermission = hasPermission, onChangeHasPermission = { hasPermission = it })
            } else {
                Text(stringResource(R.string.private_share_dialog_text))
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                enabled = !isCopyright || hasPermission
            ) {
                Text(stringResource(R.string.share_dialog_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.share_dialog_cancel))
            }
        }
    )
}

@Composable
private fun CopyrightNotice(
    hasPermission: Boolean,
    onChangeHasPermission: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(stringResource(R.string.copyright_share_dialog_text))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = hasPermission, role = Role.Checkbox, onValueChange = onChangeHasPermission)
                .testTag(TEST_TAG_COPYRIGHT_SHARE_CHECKBOX),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = hasPermission, onCheckedChange = null)
            Text(stringResource(R.string.copyright_share_dialog_permission))
        }
    }
}
