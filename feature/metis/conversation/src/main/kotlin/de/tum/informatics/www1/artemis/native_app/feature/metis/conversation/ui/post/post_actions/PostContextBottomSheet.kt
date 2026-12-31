package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.filled.AddReaction
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEach
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BottomSheetActionButton
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.PostColors
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.ui.EmojiPickerModalBottomSheet
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.emoji_picker.ui.getUnicodeForEmojiId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.DisplayPriority
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IAnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IBasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IReaction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IStandalonePost
import de.tum.informatics.www1.artemis.native_app.core.ui.R as UiR

internal const val TEST_TAG_POST_CONTEXT_BOTTOM_SHEET = "TEST_TAG_POST_CONTEXT_BOTTOM_SHEET"

internal val predefinedEmojiIds = listOf("joy", "+1", "heavy_plus_sign", "rocket")

internal fun testTagForMessageLinkShare(url: String) = "message_link_share_$url"
internal fun testTagForMessageFileShare(url: String) = "messageFileShare_$url"

internal fun testTagForMessageLinkCopy(url: String) = "message_link_copy_$url"

@Composable
internal fun PostContextBottomSheet(
    post: IBasePost,
    clientId: Long,
    postActions: PostActions,
    onShare: (text: String) -> Unit,
    onShareFile: (file: MessageFile) -> Unit,
    onDismissRequest: () -> Unit
) {
    var displayAllEmojis by remember { mutableStateOf(false) }

    if (displayAllEmojis) {
        postActions.onClickReaction?.let { onClickReaction ->
            EmojiPickerModalBottomSheet(
                onDismiss = onDismissRequest,
                onEmojiClicked = {
                    onDismissRequest()
                    onClickReaction(it.emojiId, true)
                }
            )
        }
        return
    }

    ModalBottomSheet(
        modifier = Modifier
            .statusBarsPadding()
            .testTag(TEST_TAG_POST_CONTEXT_BOTTOM_SHEET),
        contentWindowInsets = { WindowInsets.statusBars },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        onDismissRequest = onDismissRequest
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(Spacings.BottomSheetContentPadding)
        ) {
            postActions.onClickReaction?.let { onClickReaction ->
                EmojiReactionBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 16.dp),
                    presentReactions = post.reactions.orEmpty(),
                    clientId = clientId,
                    onReactWithEmoji = { emojiId ->
                        onDismissRequest()
                        onClickReaction(emojiId, true)
                    },
                    onRequestViewMoreEmojis = {
                        displayAllEmojis = true
                    }
                )
            }

            if (postActions.canPerformAnyAction) {
                HorizontalDivider()
            }

            postActions.onReplyInThread?.let {
                BottomSheetActionButton(
                    icon = Icons.AutoMirrored.Filled.Message,
                    text = stringResource(id = R.string.post_reply),
                    onClick = {
                        onDismissRequest()
                        it()
                    }
                )
            }

            postActions.requestEditPost?.let {
                BottomSheetActionButton(
                    icon = Icons.Default.Edit,
                    text = stringResource(id = R.string.post_edit),
                    onClick = {
                        onDismissRequest()
                        it()
                    }
                )
            }

            postActions.requestDeletePost?.let {
                BottomSheetActionButton(
                    icon = Icons.Default.Delete,
                    text = stringResource(id = R.string.post_delete),
                    onClick = {
                        onDismissRequest()
                        it()
                    }
                )
            }

            BottomSheetActionButton(
                icon = Icons.Default.ContentCopy,
                text = stringResource(id = R.string.post_copy_text),
                onClick = {
                    onDismissRequest()
                    postActions.onCopyText()
                }
            )

            postActions.createShareText?.let { createShareText ->
                BottomSheetActionButton(
                    icon = Icons.Default.Share,
                    text = stringResource(id = R.string.post_share),
                    onClick = {
                        // The text is taken now, so a later update of the post does not change what is shared
                        val text = createShareText()
                        onDismissRequest()
                        onShare(text)
                    }
                )
            }

            postActions.onCopyLink?.let { onCopyLink ->
                BottomSheetActionButton(
                    icon = Icons.Default.Link,
                    text = stringResource(id = R.string.post_copy_link),
                    onClick = {
                        onDismissRequest()
                        onCopyLink()
                    }
                )
            }

            if (postActions.onResolvePost != null && post is IAnswerPost) {
                BottomSheetActionButton(
                    icon = if (post.resolvesPost) Icons.Default.Clear else Icons.Default.Check,
                    text = if (post.resolvesPost) stringResource(id = R.string.post_does_not_resolve) else stringResource(
                        id = R.string.post_resolves
                    ),
                    onClick = {
                        onDismissRequest()
                        postActions.onResolvePost.invoke()
                    }
                )
            }

            if (postActions.onPinPost != null && post is IStandalonePost) {
                val isPinned = post.displayPriority == DisplayPriority.PINNED
                BottomSheetActionButton(
                    icon = if (isPinned) ImageVector.vectorResource(R.drawable.unpin) else ImageVector.vectorResource(
                        R.drawable.pin
                    ),
                    text = if (isPinned) stringResource(id = R.string.post_unpin) else stringResource(
                        id = R.string.post_pin
                    ),
                    onClick = {
                        onDismissRequest()
                        postActions.onPinPost.invoke()
                    }
                )
            }

            if (postActions.onForwardPost != null) {
                BottomSheetActionButton(
                    icon = ImageVector.vectorResource(R.drawable.forward),
                    text = stringResource(id = R.string.post_forward),
                    onClick = {
                        onDismissRequest()
                        postActions.onForwardPost.invoke()
                    }
                )
            }

            if (postActions.onSavePost != null) {
                val isSaved = post.isSaved == true
                BottomSheetActionButton(
                    icon = if (isSaved) Icons.Default.BookmarkRemove else Icons.Default.BookmarkAdd,
                    text = if (isSaved) stringResource(id = R.string.post_unsave) else stringResource(
                        id = R.string.post_save
                    ),
                    onClick = {
                        onDismissRequest()
                        postActions.onSavePost.invoke()
                    }
                )
            }

            val files = remember(postActions) { postActions.findFiles() }
            if (files.isNotEmpty()) {
                MessageFilesSection(
                    files = files,
                    onShareFile = { file ->
                        onDismissRequest()
                        onShareFile(file)
                    }
                )
            }

            val links = remember(postActions) { postActions.findLinks() }
            if (links.isNotEmpty()) {
                MessageLinksSection(
                    links = links,
                    onShareLink = { url ->
                        onDismissRequest()
                        onShare(url)
                    },
                    onCopyLink = { url ->
                        onDismissRequest()
                        postActions.onCopyUrl(url)
                    }
                )
            }
        }
    }
}

@Composable
private fun MessageFilesSection(
    files: List<MessageFile>,
    onShareFile: (file: MessageFile) -> Unit
) {
    HorizontalDivider()

    Text(
        modifier = Modifier.padding(top = 8.dp),
        text = stringResource(id = R.string.post_files_title),
        style = MaterialTheme.typography.labelLarge
    )

    files.fastForEach { file ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (file.isImage) Icons.Default.Image else Icons.Default.AttachFile,
                contentDescription = null
            )

            Text(
                modifier = Modifier.weight(1f),
                text = file.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            IconButton(
                modifier = Modifier.testTag(testTagForMessageFileShare(file.file.url)),
                onClick = { onShareFile(file) }
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = stringResource(id = R.string.post_file_share)
                )
            }
        }
    }
}

@Composable
private fun MessageLinksSection(
    links: List<String>,
    onShareLink: (url: String) -> Unit,
    onCopyLink: (url: String) -> Unit
) {
    HorizontalDivider()

    Text(
        modifier = Modifier.padding(top = 8.dp),
        text = stringResource(id = R.string.post_links_title),
        style = MaterialTheme.typography.labelLarge
    )

    links.fastForEach { url ->
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                modifier = Modifier.weight(1f),
                text = MessageLinks.shorten(url),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            IconButton(
                modifier = Modifier.testTag(testTagForMessageLinkShare(url)),
                onClick = { onShareLink(url) }
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = stringResource(id = R.string.post_link_share)
                )
            }

            IconButton(
                modifier = Modifier.testTag(testTagForMessageLinkCopy(url)),
                onClick = { onCopyLink(url) }
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = stringResource(id = UiR.string.copy_link)
                )
            }
        }
    }
}

@Composable
private fun EmojiReactionBar(
    modifier: Modifier,
    clientId: Long,
    presentReactions: List<IReaction>,
    onReactWithEmoji: (emojiId: String) -> Unit,
    onRequestViewMoreEmojis: () -> Unit
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        val buttonModifier = Modifier.size(40.dp)

        predefinedEmojiIds.fastForEach { emojiId ->
            val alreadyExists = remember(presentReactions, emojiId, clientId) {
                presentReactions.any { it.creatorId == clientId && it.emojiId == emojiId }
            }

            EmojiButton(
                modifier = buttonModifier,
                onClick = { onReactWithEmoji(emojiId) },
                disabled = alreadyExists
            ) {
                Text(
                    modifier = Modifier.padding(4.dp),
                    text = getUnicodeForEmojiId(emojiId = emojiId),
                )
            }
        }

        EmojiButton(
            modifier = buttonModifier,
            onClick = onRequestViewMoreEmojis,
            disabled = false
        ) {
            Icon(
                imageVector = Icons.Default.AddReaction,
                contentDescription = null
            )
        }
    }
}

@Composable
private fun EmojiButton(
    modifier: Modifier,
    disabled: Boolean,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(
                color = if (!disabled) PostColors.EmojiChipColors.background else PostColors.EmojiChipColors.selectedBackgound,
                shape = CircleShape
            )
            .let {
                if (!disabled) {
                    it.clickable(onClick = onClick)
                } else it
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}