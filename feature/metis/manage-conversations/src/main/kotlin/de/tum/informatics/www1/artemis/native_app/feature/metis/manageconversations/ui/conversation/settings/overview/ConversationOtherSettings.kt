package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.overview

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.alert.MarkdownTextAlertDialog
import de.tum.informatics.www1.artemis.native_app.core.ui.common.ArtemisSection
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat

/**
 * Whether the user may leave the conversation, following the rule of the iOS app: only members can leave, never a
 * one-to-one chat, and not a channel they created (the server refuses to deregister the creator) or a course-wide
 * channel (every course member belongs to it).
 */
internal fun canLeaveConversation(conversation: Conversation): Boolean = when (conversation) {
    is OneToOneChat -> false
    is GroupChat -> conversation.isMember
    is ChannelChat -> conversation.isMember && !conversation.isCreator && !conversation.isCourseWide
}

@Composable
internal fun ConversationOtherSettings(
    modifier: Modifier,
    conversation: Conversation,
    onLeaveConversation: () -> Unit,
    onToggleChannelArchivation: () -> Unit,
    onToggleChannelPrivacy: () -> Unit,
    onDeleteChannel: () -> Unit
) {
    var displayLeaveConversationDialog by remember { mutableStateOf(false) }
    var displayArchiveChannelDialog by remember { mutableStateOf(false) }
    var displayDeleteChannelDialog by remember { mutableStateOf(false) }
    var displayChannelPrivacyDialog by remember { mutableStateOf(false) }

    val buttonModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)

    val isChannel = conversation is ChannelChat
    val isCreator = (conversation as? ChannelChat)?.isCreator == true
    val hasChannelModerationRights = (conversation as? ChannelChat)?.hasChannelModerationRights == true
    val isChannelModerator = (conversation as? ChannelChat)?.isChannelModerator == true
    val isTutorialGroupChannel = (conversation as? ChannelChat)?.tutorialGroupId != null ||
            (conversation as? ChannelChat)?.tutorialGroupTitle != null
    val canDeleteChannels = isChannel && !isTutorialGroupChannel && hasChannelModerationRights && isChannelModerator && isCreator
    val canLeave = canLeaveConversation(conversation)
    val hasButtons = canLeave || canDeleteChannels || hasChannelModerationRights

    if (!hasButtons || conversation is OneToOneChat) {
        return
    }

    ArtemisSection(
        modifier = modifier,
        title = stringResource(id = R.string.conversation_settings_section_other)
    ) {
        if (canLeave) {
            OutlinedButton(
                modifier = buttonModifier,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                onClick = { displayLeaveConversationDialog = true }
            ) {
                Icon(imageVector = Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(
                        id = if (isChannel) {
                            R.string.conversation_settings_section_other_leave_channel
                        } else {
                            R.string.conversation_settings_section_other_leave_conversation
                        }
                    )
                )
            }
        }

        if (conversation is ChannelChat) {
            // Archive/Unarchive, Delete and Toggle Channel Privacy Buttons
            if (conversation.hasChannelModerationRights) {
                OutlinedButton(
                    modifier = buttonModifier,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    onClick = { displayChannelPrivacyDialog = true }
                ) {
                    Icon(
                        imageVector = if (conversation.isPublic) Icons.Default.Lock else Icons.Default.Numbers,
                        contentDescription = null
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = stringResource(
                            id = if (conversation.isPublic) {
                                R.string.conversation_settings_section_channel_toggle_privacy_private
                            } else {
                                R.string.conversation_settings_section_channel_toggle_privacy_public
                            }
                        )
                    )
                }

                OutlinedButton(
                    modifier = buttonModifier,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    onClick = { displayArchiveChannelDialog = true }
                ) {
                    Icon(
                        imageVector = if (conversation.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                        contentDescription = null
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = stringResource(
                            id = if (conversation.isArchived) {
                                R.string.conversation_settings_section_other_unarchive_channel
                            } else {
                                R.string.conversation_settings_section_other_archive_channel
                            }
                        )
                    )
                }
            }

            if (canDeleteChannels) {
                OutlinedButton(
                    modifier = buttonModifier,
                    onClick = { displayDeleteChannelDialog = true },
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    border = BorderStroke(1.dp, SolidColor(MaterialTheme.colorScheme.error))
                ) {
                    Icon(imageVector = Icons.Filled.Delete, contentDescription = null)

                    Spacer(modifier = Modifier.width(8.dp))

                    Text(
                        text = stringResource(R.string.conversation_settings_section_delete_channel)
                    )
                }
            }
        }
    }

    if (displayLeaveConversationDialog && canLeave) {
        LeaveConversationDialog(
            conversation = conversation,
            onLeaveConversation = {
                displayLeaveConversationDialog = false
                onLeaveConversation()
            },
            onDismiss = { displayLeaveConversationDialog = false }
        )
    }

    if (displayArchiveChannelDialog && conversation is ChannelChat) {
        ArchiveChannelDialog(
            conversation = conversation,
            onToggleChannelArchivation = {
                displayArchiveChannelDialog = false
                onToggleChannelArchivation()
            },
            onDismiss = { displayArchiveChannelDialog = false }
        )
    }

    if (displayDeleteChannelDialog && conversation is ChannelChat) {
        DeleteChannelDialog(
            conversation = conversation,
            onDeleteChannel = onDeleteChannel,
            onDismiss = { displayDeleteChannelDialog = false }
        )
    }

    if (displayChannelPrivacyDialog && conversation is ChannelChat) {
        ChannelPrivacyToggleDialog(
            conversation = conversation,
            onToggleChannelPrivacy = {
                displayChannelPrivacyDialog = false
                onToggleChannelPrivacy()
            },
            onDismiss = { displayChannelPrivacyDialog = false }
        )
    }

}

@Composable
private fun DeleteChannelDialog(
    conversation: ChannelChat,
    onDeleteChannel: () -> Unit,
    onDismiss: () -> Unit
) {
    MarkdownTextAlertDialog(
        title = stringResource(R.string.conversation_settings_section_delete_channel_title),
        text = stringResource(
            R.string.conversation_settings_section_delete_channel_message,
            conversation.name
        ),
        confirmButtonText = stringResource(R.string.conversation_settings_section_delete_channel),
        dismissButtonText = stringResource(R.string.conversation_settings_section_delete_channel_negative),
        onPressPositiveButton = {
            onDismiss()
            onDeleteChannel()
        },
        onDismissRequest = onDismiss
    )
}

@Composable
private fun LeaveConversationDialog(
    conversation: Conversation,
    onLeaveConversation: () -> Unit,
    onDismiss: () -> Unit
) {
    val title = if (conversation is ChannelChat) {
        stringResource(id = R.string.conversation_settings_dialog_leave_channel_title)
    } else {
        stringResource(id = R.string.conversation_settings_dialog_leave_conversation_title)
    }

    val text = when {
        conversation !is ChannelChat -> stringResource(id = R.string.conversation_settings_dialog_leave_conversation_message)
        conversation.isPublic -> stringResource(id = R.string.conversation_settings_dialog_leave_channel_message_public, conversation.name)
        else -> stringResource(id = R.string.conversation_settings_dialog_leave_channel_message_private, conversation.name)
    }

    val confirmButtonText = if (conversation is ChannelChat) {
        stringResource(id = R.string.conversation_settings_dialog_leave_channel_positive)
    } else {
        stringResource(id = R.string.conversation_settings_dialog_leave_conversation_positive)
    }

    MarkdownTextAlertDialog(
        title = title,
        text = text,
        confirmButtonText = confirmButtonText,
        dismissButtonText = stringResource(id = R.string.conversation_settings_dialog_leave_conversation_negative),
        onPressPositiveButton = onLeaveConversation,
        onDismissRequest = onDismiss
    )
}

@Composable
private fun ArchiveChannelDialog(
    conversation: ChannelChat,
    onToggleChannelArchivation: () -> Unit,
    onDismiss: () -> Unit
) {
    val doArchive = !conversation.isArchived
    val channelName = conversation.name

    val titleRes = if (doArchive)
        R.string.conversation_settings_dialog_archive_channel_title
    else
        R.string.conversation_settings_dialog_unarchive_channel_title

    val messageRes = if (doArchive)
        R.string.conversation_settings_dialog_archive_channel_message
    else
        R.string.conversation_settings_dialog_unarchive_channel_message

    val confirmRes = if (doArchive)
        R.string.conversation_settings_dialog_archive_channel_positive
    else
        R.string.conversation_settings_dialog_unarchive_channel_positive

    val dismissRes = if (doArchive)
        R.string.conversation_settings_dialog_archive_channel_negative
    else
        R.string.conversation_settings_dialog_unarchive_channel_negative

    MarkdownTextAlertDialog(
        title = stringResource(id = titleRes),
        text = stringResource(id = messageRes, channelName),
        confirmButtonText = stringResource(id = confirmRes),
        dismissButtonText = stringResource(id = dismissRes),
        onPressPositiveButton = onToggleChannelArchivation,
        onDismissRequest = onDismiss
    )
}

@Composable
private fun ChannelPrivacyToggleDialog(
    conversation: ChannelChat,
    onToggleChannelPrivacy: () -> Unit,
    onDismiss: () -> Unit
) {
    val makePublic = !conversation.isPublic

    val titleRes = if (makePublic) {
        R.string.conversation_settings_section_channel_toggle_privacy_title_public
    } else {
        R.string.conversation_settings_section_channel_toggle_privacy_title_private
    }

    val messageRes = if (makePublic) {
        R.string.conversation_settings_section_channel_toggle_privacy_message_public
    } else {
        R.string.conversation_settings_section_channel_toggle_privacy_message_private
    }

    val confirmRes = if (makePublic) {
        R.string.conversation_settings_section_channel_toggle_privacy_public_button
    } else {
        R.string.conversation_settings_section_channel_toggle_privacy_private_button
    }

    MarkdownTextAlertDialog(
        title = stringResource(id = titleRes),
        text = stringResource(id = messageRes),
        confirmButtonText = stringResource(id = confirmRes),
        dismissButtonText = stringResource(id = R.string.conversation_settings_section_channel_toggle_privacy_negative),
        onPressPositiveButton = onToggleChannelPrivacy,
        onDismissRequest = onDismiss
    )
}
