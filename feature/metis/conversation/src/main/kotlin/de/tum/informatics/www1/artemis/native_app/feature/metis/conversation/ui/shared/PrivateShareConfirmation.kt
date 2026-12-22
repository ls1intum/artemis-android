package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.ui.ShareText
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat

internal const val TEST_TAG_PRIVATE_SHARE_DIALOG = "TEST_TAG_PRIVATE_SHARE_DIALOG"

/**
 * Whether only the members of the conversation can see it, so that sharing out of it needs a confirmation.
 */
internal val Conversation.isPrivate: Boolean
    get() = when (this) {
        is OneToOneChat -> true
        is GroupChat -> true
        is ChannelChat -> !isPublic
    }

private class PendingShare(
    val text: String,
    val subject: String?
)

/**
 * Returns a function that shares text out of the app. Out of a private conversation, see [isPrivate], it first
 * asks the user in a dialog. A conversation that is not loaded yet, [isConversationPrivate] null, counts as private.
 * Call it outside of surfaces that dismiss themselves before the share runs, such as bottom sheets and menus, and
 * outside of lazy list items, which are disposed when they scroll out, so that the dialog stays. The dialog state
 * is keyed on [key] and keeps the text it was given.
 */
@Composable
internal fun rememberPrivateShareConfirmation(
    isConversationPrivate: Boolean?,
    key: Any?
): (text: String, subject: String?) -> Unit {
    val context = LocalContext.current
    val requiresConfirmation = isConversationPrivate ?: true
    var pendingShare: PendingShare? by remember(key) { mutableStateOf(null) }

    pendingShare?.let { share ->
        AlertDialog(
            modifier = Modifier.testTag(TEST_TAG_PRIVATE_SHARE_DIALOG),
            onDismissRequest = { pendingShare = null },
            title = { Text(stringResource(R.string.private_share_dialog_title)) },
            text = { Text(stringResource(R.string.private_share_dialog_text)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingShare = null
                        ShareText.share(context, share.text, share.subject)
                    }
                ) {
                    Text(stringResource(R.string.private_share_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingShare = null }) {
                    Text(stringResource(R.string.private_share_dialog_cancel))
                }
            }
        )
    }

    return remember(key, requiresConfirmation, context) {
        { text, subject ->
            if (requiresConfirmation) {
                pendingShare = PendingShare(text, subject)
            } else {
                ShareText.share(context, text, subject)
            }
        }
    }
}
