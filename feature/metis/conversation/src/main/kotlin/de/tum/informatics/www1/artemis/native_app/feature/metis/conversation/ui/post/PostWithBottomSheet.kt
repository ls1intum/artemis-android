package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post

import android.widget.Toast
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.PostColors
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.model.LinkPreview
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.ChatListItem
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.EmojiSelection
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.ForwardMessageUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostActions
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostContextBottomSheet
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostForwardBottomSheet
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.PostReactionBottomSheet
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.MessageShare
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.DisplayPriority
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IAnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IBasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IStandalonePost

fun getTestTagForPost(clientPostId: Long) = "post_$clientPostId"

/**
 * Wrapps [PostItem] and can display the bottom sheet for the post. [messageShare] comes from
 * rememberMessageShare outside of the list, so that its dialog outlives the list item.
 */
@Composable
internal fun PostWithBottomSheet(
    modifier: Modifier,
    post: IBasePost?,
    chatListItem: ChatListItem.PostItem,
    isMarkedAsDeleteList: SnapshotStateList<IBasePost>,
    postActions: PostActions,
    linkPreviews: List<LinkPreview>,
    forwardMessageUseCase: ForwardMessageUseCase,
    displayForwardBottomSheet: Boolean,
    clientId: Long,
    displayHeader: Boolean,
    joinedItemType: PostItemViewJoinedType,
    onRemoveLinkPreview: (LinkPreview) -> Unit,
    dismissForwardBottomSheet: () -> Unit,
    messageShare: MessageShare,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    var displayBottomSheet by remember(post, chatListItem) { mutableStateOf(false) }
    var displayReactionBottomSheet by remember(post, chatListItem) { mutableStateOf(false) }
    var emojiSelection: EmojiSelection by remember { mutableStateOf(EmojiSelection.ALL) }

    val isPinned = post is IStandalonePost && post.displayPriority == DisplayPriority.PINNED
    val isResolving = post is IAnswerPost && post.resolvesPost
    val isSaved = post?.isSaved == true

    val cardColor = when {
        isResolving -> PostColors.StatusBackground.resolving
        isPinned -> PostColors.StatusBackground.pinned
        isSaved -> PostColors.StatusBackground.saved
        else -> MaterialTheme.colorScheme.background
    }

    val cardShape: Shape = when (joinedItemType) {
        PostItemViewJoinedType.HEADER -> MaterialTheme.shapes.small.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd = CornerSize(0.dp)
        )
        PostItemViewJoinedType.FOOTER -> MaterialTheme.shapes.small.copy(
            topStart = CornerSize(0.dp),
            topEnd = CornerSize(0.dp)
        )
        PostItemViewJoinedType.JOINED, PostItemViewJoinedType.PARENT -> MaterialTheme.shapes.small.copy(all = CornerSize(0.dp))
        PostItemViewJoinedType.SINGLE -> MaterialTheme.shapes.small
    }

    val applyPaddingToModifier: @Composable (modifier: Modifier, paddingValue: Dp) -> Modifier =
        { mod, paddingValue ->
            when (joinedItemType) {
                PostItemViewJoinedType.HEADER -> mod.padding(top = paddingValue, bottom = 0.dp)
                PostItemViewJoinedType.FOOTER -> mod.padding(top = 0.dp, bottom = paddingValue)
                PostItemViewJoinedType.SINGLE -> mod.padding(
                    vertical = paddingValue
                )
                PostItemViewJoinedType.JOINED -> mod.padding(vertical = 0.dp)
                PostItemViewJoinedType.PARENT -> mod.padding(0.dp)
            }
        }

    val cardModifier = applyPaddingToModifier(modifier, 4.dp)
    val innerModifier = applyPaddingToModifier(
        Modifier.testTag(getTestTagForPost(post?.serverPostId ?: post.hashCode().toLong())),
        Spacings.Post.innerSpacing
    )

    Card(
        modifier = cardModifier,
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = cardColor)
    ){
        PostItem(
            modifier = innerModifier,
            post = post,
            chatListItem = chatListItem,
            clientId = clientId,
            displayHeader = displayHeader,
            postItemViewJoinedType = joinedItemType,
            isMarkedAsDeleteList = isMarkedAsDeleteList,
            postActions = postActions,
            linkPreviews = linkPreviews,
            onRemoveLinkPreview = onRemoveLinkPreview,
            onClick = onClick,
            onLongClick = {
                // Release the composer first to request the keyboard to close before the sheet opens.
                focusManager.clearFocus()
                displayBottomSheet = true
            },
            onRequestRetrySend = postActions.onRequestRetrySend,
            onShowReactionsBottomSheet = {
                emojiSelection = it
                // Release the composer first to request the keyboard to close before the reactions sheet opens.
                focusManager.clearFocus()
                displayReactionBottomSheet = true
            }
        )
    }

    if (displayBottomSheet && post != null) {
        PostContextBottomSheet(
            postActions = postActions,
            post = post,
            clientId = clientId,
            onShare = { text -> messageShare.shareText(text, postActions.shareSubject) },
            onShareFile = messageShare.shareFile,
            onDismissRequest = {
                displayBottomSheet = false
            }
        )
    }

    if (displayReactionBottomSheet && post != null) {
        PostReactionBottomSheet(
            post = post,
            emojiSelection = emojiSelection,
            onDismissRequest = {
                displayReactionBottomSheet = false
            }
        )
    }

    if (displayForwardBottomSheet && post != null) {
        PostForwardBottomSheet(
            chatListItem = chatListItem,
            forwardMessageUseCase = forwardMessageUseCase,
            onDismissRequest = { success ->
                dismissForwardBottomSheet()
                if (success){
                    Toast.makeText(context, R.string.post_forward_success, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}