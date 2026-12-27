package de.tum.informatics.www1.artemis.native_app.feature.iris.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.alert.TextAlertDialog
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.ArtemisTopAppBar
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.about.AboutIrisSheet
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.IrisCitation
import de.tum.informatics.www1.artemis.native_app.feature.iris.citation.IrisCitationSheet
import de.tum.informatics.www1.artemis.native_app.feature.iris.context.IrisContextSheet
import de.tum.informatics.www1.artemis.native_app.feature.iris.context.displayName
import de.tum.informatics.www1.artemis.native_app.feature.iris.list.DeleteChatDialog
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisCitationSource
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisMessage
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSender
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.icon
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
internal fun IrisChatScreen(
    modifier: Modifier = Modifier,
    courseId: Long,
    sessionId: Long,
    draft: String?,
    context: IrisContext? = null,
    navigationIcon: @Composable () -> Unit,
    onOpenChat: (sessionId: Long, draft: String?) -> Unit,
    onOpenDestination: (IrisDestination) -> Unit,
    onDeleted: () -> Unit,
    onTitleChange: () -> Unit
) {
    val viewModel = koinViewModel<IrisChatViewModel>(key = "iris|$sessionId") {
        parametersOf(courseId, sessionId, context)
    }
    // The chat can be known already, on a tablet it stays in memory.
    var isDraftOffered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(viewModel) {
        if (draft != null && !isDraftOffered) viewModel.offerDraft(draft)
        isDraftOffered = true
    }
    val state by viewModel.state.collectAsState()

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(viewModel, lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.observe() }
    }

    val currentOnOpenChat by rememberUpdatedState(onOpenChat)
    val currentOnDeleted by rememberUpdatedState(onDeleted)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is IrisChatEvent.OpenChat -> currentOnOpenChat(event.sessionId, event.draft)
                IrisChatEvent.Deleted -> currentOnDeleted()
            }
        }
    }

    val title = state.conversation.title
    var knownTitle by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(title) {
        // The first title is the one the list already shows.
        if (title != null && state.conversation.isLoaded) {
            if (knownTitle != null && knownTitle != title) onTitleChange()
            knownTitle = title
        }
    }

    IrisChatScreen(
        modifier = modifier,
        state = state,
        draft = viewModel.draft,
        navigationIcon = navigationIcon,
        actions = IrisChatActions(
            onDraftChange = viewModel::updateDraft,
            onSend = viewModel::send,
            onReload = viewModel::reload,
            onRetry = viewModel::retry,
            onAskInNewChat = viewModel::askInNewChat,
            onRate = viewModel::rate,
            onNewChat = viewModel::openNewChat,
            onDelete = viewModel::delete,
            onDismissNotice = viewModel::dismissNotice,
            onSelectContext = viewModel::selectContext,
            findDestination = viewModel::destination,
            onOpenDestination = onOpenDestination
        )
    )
}

internal data class IrisChatActions(
    val onDraftChange: (String) -> Unit = {},
    val onSend: () -> Unit = {},
    val onReload: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onAskInNewChat: () -> Unit = {},
    val onRate: (messageId: Long, isHelpful: Boolean) -> Unit = { _, _ -> },
    val onNewChat: () -> Unit = {},
    val onDelete: () -> Unit = {},
    val onDismissNotice: () -> Unit = {},
    val onSelectContext: (IrisContext?) -> Unit = {},
    val findDestination: suspend (IrisCitation, IrisCitationSource) -> IrisDestination = { citation, source ->
        citation.destination(source, currentVersion = null)
    },
    val onOpenDestination: (IrisDestination) -> Unit = {}
)

@Composable
internal fun IrisChatScreen(
    modifier: Modifier = Modifier,
    state: IrisChatState,
    draft: String,
    navigationIcon: @Composable () -> Unit,
    actions: IrisChatActions
) {
    val conversation = state.conversation
    Scaffold(
        modifier = modifier,
        topBar = {
            ArtemisTopAppBar(
                title = {
                    Text(
                        text = conversation.title ?: stringResource(R.string.iris_new_chat),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = navigationIcon,
                actions = { ChatMenu(isEnabled = !state.isLeaving, onNewChat = actions.onNewChat, onDelete = actions.onDelete) }
            )
        }
    ) { padding ->
        BasicDataStateUi(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding),
            dataState = when {
                conversation.isLoaded -> DataState.Success(conversation)
                state.loadFailure != null -> DataState.Failure(IllegalStateException(state.loadFailure.name))
                else -> DataState.Loading()
            },
            loadingText = stringResource(R.string.iris_chat_loading),
            failureText = stringResource(R.string.iris_chat_failed),
            retryButtonText = stringResource(R.string.iris_try_again),
            enablePullToRefresh = false,
            onClickRetry = actions.onReload
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Messages(modifier = Modifier.weight(1f), state = state, actions = actions)
                ChatInput(state = state, draft = draft, actions = actions)
            }
        }
    }

    state.notice?.let { notice ->
        TextAlertDialog(
            title = null,
            text = stringResource(notice.text),
            confirmButtonText = stringResource(android.R.string.ok),
            dismissButtonText = null,
            onPressPositiveButton = actions.onDismissNotice,
            onDismissRequest = actions.onDismissNotice
        )
    }
}

private val IrisChatNotice.text: Int
    get() = when (this) {
        IrisChatNotice.NotSent -> R.string.iris_notice_not_sent
        IrisChatNotice.RateLimited -> R.string.iris_notice_rate_limited
        IrisChatNotice.Forbidden -> R.string.iris_notice_forbidden
        IrisChatNotice.NotRated -> R.string.iris_notice_not_rated
        IrisChatNotice.NotDeleted -> R.string.iris_notice_not_deleted
        IrisChatNotice.NoNewChat -> R.string.iris_notice_no_new_chat
    }

@Composable
private fun ChatMenu(isEnabled: Boolean, onNewChat: () -> Unit, onDelete: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    var isAboutOpen by rememberSaveable { mutableStateOf(false) }
    var isDeleteDialogOpen by rememberSaveable { mutableStateOf(false) }

    Box {
        IconButton(onClick = { isOpen = true }, enabled = isEnabled) {
            Icon(imageVector = Icons.Default.MoreVert, contentDescription = stringResource(R.string.iris_chat_menu))
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.iris_new_chat)) },
                onClick = {
                    isOpen = false
                    onNewChat()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.iris_about)) },
                onClick = {
                    isOpen = false
                    isAboutOpen = true
                }
            )
            DropdownMenuItem(
                text = {
                    Text(text = stringResource(R.string.iris_delete_chat), color = MaterialTheme.colorScheme.error)
                },
                onClick = {
                    isOpen = false
                    isDeleteDialogOpen = true
                }
            )
        }
    }

    if (isAboutOpen) AboutIrisSheet(onDismiss = { isAboutOpen = false })

    if (isDeleteDialogOpen) {
        DeleteChatDialog(
            onConfirm = {
                isDeleteDialogOpen = false
                onDelete()
            },
            onDismiss = { isDeleteDialogOpen = false }
        )
    }
}

@Composable
private fun Messages(modifier: Modifier, state: IrisChatState, actions: IrisChatActions) {
    val messages = remember(state.conversation.messages) { state.conversation.messages.filter { it.content.isNotEmpty() } }
    if (messages.isEmpty()) {
        EmptyChat(modifier)
        return
    }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val lastQuestion = messages.indexOfLast { it.sender == IrisSender.User }

    // With the question at the top, a long answer can be read from its beginning.
    // Whoever comes back to the chat continues to read where they were.
    val anchor = if (lastQuestion == -1) messages.lastIndex else lastQuestion
    var shownAnchorId: Long? by rememberSaveable { mutableStateOf(null) }
    LaunchedEffect(messages[anchor].id) {
        val anchorId = messages[anchor].id
        if (anchorId == null || anchorId != shownAnchorId) listState.scrollToItem(anchor)
        shownAnchorId = anchorId
    }

    var openedCitations: String? by rememberSaveable { mutableStateOf(null) }
    ProvideIrisMarkwon(onOpenCitations = { openedCitations = it }) {
        // Inside, because the text of a source can contain links as well.
        openedCitations?.let(messages::findCitations)?.let { citations ->
            IrisCitationSheet(
                citations = citations,
                sources = state.conversation.citationSources,
                findDestination = actions.findDestination,
                onOpen = actions.onOpenDestination,
                onDismiss = { openedCitations = null }
            )
        }
        Box(modifier = modifier) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(Spacings.ScreenHorizontalSpacing),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                itemsIndexed(items = messages, key = { index, message -> message.id ?: -index.toLong() - 1 }) { _, message ->
                    IrisMessageRow(
                        message = message,
                        courseId = state.conversation.courseId,
                        onRate = actions.onRate,
                        onOpenDestination = actions.onOpenDestination
                    )
                }
                item(key = "status") { RunStatus(state = state, actions = actions) }
            }

            if (listState.canScrollForward) {
                SmallFloatingActionButton(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp),
                    onClick = {
                        coroutineScope.launch { listState.animateScrollToItem(listState.layoutInfo.totalItemsCount - 1) }
                    }
                ) {
                    Icon(
                        imageVector = Icons.Default.ArrowDownward,
                        contentDescription = stringResource(R.string.iris_scroll_to_latest)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyChat(modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(Spacings.ScreenHorizontalSpacing),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            modifier = Modifier.size(80.dp),
            painter = painterResource(R.drawable.iris_logo),
            contentDescription = null
        )
        Text(
            text = stringResource(R.string.iris_empty_chat),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * What Iris is doing, below the last message.
 */
@Composable
private fun RunStatus(state: IrisChatState, actions: IrisChatActions) {
    Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
        when (state.conversation.run) {
            is IrisRun.Waiting -> Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                Text(
                    text = stringResource(R.string.iris_thinking),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IrisRun.Failed -> {
                Text(text = stringResource(R.string.iris_run_failed), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = actions.onRetry) {
                    Text(
                        stringResource(
                            if (state.conversation.resendableMessageId == null) {
                                R.string.iris_edit_question_again
                            } else {
                                R.string.iris_try_again
                            }
                        )
                    )
                }
            }

            IrisRun.StatusUnknown -> {
                Text(stringResource(R.string.iris_run_unknown))
                TextButton(onClick = actions.onReload) {
                    Text(stringResource(R.string.iris_refresh))
                }
                TextButton(onClick = actions.onAskInNewChat, enabled = !state.isLeaving) {
                    Text(stringResource(R.string.iris_ask_in_new_chat))
                }
            }

            IrisRun.None -> if (state.conversation.lastMessage?.sender == IrisSender.Iris) {
                Text(
                    modifier = Modifier.fillMaxWidth(),
                    text = stringResource(R.string.iris_disclaimer),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun ChatInput(
    state: IrisChatState,
    draft: String,
    actions: IrisChatActions
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val isSending = state.delivery == IrisChatState.Delivery.Sending
    val canSend = state.canSend && draft.isNotBlank()
    val send = {
        keyboard?.hide()
        actions.onSend()
    }
    var isContextSheetOpen by rememberSaveable { mutableStateOf(false) }
    if (isContextSheetOpen) {
        IrisContextSheet(
            courseId = state.conversation.courseId,
            selected = state.displayedContext,
            onSelect = actions.onSelectContext,
            onDismiss = { isContextSheetOpen = false }
        )
    }

    Column(
        modifier = Modifier
            .padding(horizontal = Spacings.ScreenHorizontalSpacing)
            .padding(bottom = 8.dp)
    ) {
        // Whatever is left: next to a keyboard in landscape, the text field needs the height.
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp)
        ) {
            if (state.delivery == IrisChatState.Delivery.Unconfirmed) {
                Column(modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                    Text(
                        text = stringResource(R.string.iris_delivery_unconfirmed),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    TextButton(onClick = send, enabled = canSend) {
                        Text(stringResource(R.string.iris_send_again))
                    }
                }
            }
            ContextChip(
                context = state.displayedContext,
                isEnabled = !isSending,
                onChange = { isContextSheetOpen = true },
                onRemove = { actions.onSelectContext(null) }
            )
        }
        OutlinedTextField(
            modifier = Modifier.fillMaxWidth(),
            value = draft,
            onValueChange = actions.onDraftChange,
            readOnly = isSending,
            placeholder = { Text(stringResource(R.string.iris_ask_placeholder)) },
            maxLines = 5,
            trailingIcon = {
                if (isSending) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                } else if (state.delivery == IrisChatState.Delivery.Idle) {
                    IconButton(onClick = send, enabled = canSend) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.iris_send)
                        )
                    }
                }
            }
        )
    }
}

@Composable
private fun ContextChip(
    context: IrisContext?,
    isEnabled: Boolean,
    onChange: () -> Unit,
    onRemove: () -> Unit
) {
    if (context == null) {
        AssistChip(
            onClick = onChange,
            enabled = isEnabled,
            label = { Text(stringResource(R.string.iris_context_add)) },
            leadingIcon = { Icon(imageVector = Icons.Default.Add, contentDescription = null) }
        )
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        InputChip(
            modifier = Modifier.weight(1f, fill = false),
            selected = true,
            onClick = onChange,
            enabled = isEnabled,
            label = { Text(text = context.displayName(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            leadingIcon = { Icon(imageVector = context.mode.icon, contentDescription = null) }
        )
        IconButton(onClick = onRemove, enabled = isEnabled) {
            Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(R.string.iris_context_remove))
        }
    }
}
