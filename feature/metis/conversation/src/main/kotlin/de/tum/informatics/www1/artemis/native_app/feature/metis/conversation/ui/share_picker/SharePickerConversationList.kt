package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicSearchTextField
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.common.ConversationIcon

fun testTagForSharePickerConversation(conversationId: Long) = "share_picker_conversation_$conversationId"

/**
 * The conversations of a course that a share can be picked for, with a search. Conversations that the user cannot
 * post in are shown, but disabled with the reason.
 * @param fullConversationId the conversation that refused the share, as it holds the most shares already.
 */
@Composable
fun SharePickerConversationList(
    modifier: Modifier,
    conversations: DataState<List<Conversation>>,
    query: String,
    onUpdateQuery: (String) -> Unit,
    fullConversationId: Long?,
    onClickRetry: () -> Unit,
    onClickConversation: (Conversation) -> Unit
) {
    Column(modifier = modifier) {
        BasicSearchTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            hint = stringResource(id = R.string.share_picker_conversation_search_hint),
            query = query,
            updateQuery = onUpdateQuery
        )

        if (fullConversationId != null) {
            Text(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                text = stringResource(id = R.string.share_picker_conversation_full),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
        }

        BasicDataStateUi(
            modifier = Modifier.fillMaxSize(),
            dataState = conversations,
            enablePullToRefresh = false,
            onClickRetry = onClickRetry
        ) { loaded ->
            val fallbackName = stringResource(id = R.string.share_picker_conversation_unnamed)
            val sections = remember(loaded, query, fallbackName) { sharePickerSections(loaded, query, fallbackName) }
            when {
                loaded.isEmpty() -> CenteredText(stringResource(id = R.string.share_picker_conversation_empty))
                sections.isEmpty -> CenteredText(stringResource(id = R.string.share_picker_conversation_no_results))
                else -> LazyColumn(modifier = Modifier.fillMaxSize()) {
                    section(R.string.share_picker_conversation_section_channels, sections.channels, onClickConversation)
                    section(R.string.share_picker_conversation_section_group_chats, sections.groupChats, onClickConversation)
                    section(R.string.share_picker_conversation_section_direct_messages, sections.directMessages, onClickConversation)
                }
            }
        }
    }
}

private fun LazyListScope.section(
    title: Int,
    items: List<SharePickerConversationItem>,
    onClickConversation: (Conversation) -> Unit
) {
    if (items.isEmpty()) return
    item(key = "header_$title") {
        Text(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            text = stringResource(id = title),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
        )
    }
    items(items, key = { it.conversation.id }) { item ->
        ConversationItem(item = item, onClick = { onClickConversation(item.conversation) })
    }
}

@Composable
private fun ConversationItem(item: SharePickerConversationItem, onClick: () -> Unit) {
    val reason = when (item.disabledReason) {
        SharePickerConversationItem.DisabledReason.ANNOUNCEMENTS_ONLY ->
            stringResource(id = R.string.share_picker_conversation_announcements_only)
        SharePickerConversationItem.DisabledReason.ARCHIVED -> stringResource(id = R.string.share_picker_conversation_archived)
        null -> null
    }
    ListItem(
        modifier = Modifier
            .testTag(testTagForSharePickerConversation(item.conversation.id))
            .clickable(enabled = item.isEnabled, onClick = onClick)
            .alpha(if (item.isEnabled) 1f else 0.5f),
        leadingContent = { PickerConversationIcon(item.conversation) },
        headlineContent = { Text(text = item.name) },
        supportingContent = reason?.let { { Text(text = it) } }
    )
}

@Composable
private fun PickerConversationIcon(conversation: Conversation) {
    val modifier = Modifier.size(32.dp)
    // The icon of a one-to-one chat shows its partner, which a chat may lack.
    val hasPartner = conversation !is OneToOneChat || conversation.members.any { !it.isRequestingUser }
    if (hasPartner) {
        ConversationIcon(modifier = modifier, conversation = conversation)
    } else {
        Icon(modifier = modifier, imageVector = Icons.Default.Person, contentDescription = null)
    }
}

@Composable
private fun CenteredText(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        Text(text = text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    }
}
