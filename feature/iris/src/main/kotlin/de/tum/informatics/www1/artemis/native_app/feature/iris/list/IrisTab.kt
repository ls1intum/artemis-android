package de.tum.informatics.www1.artemis.native_app.feature.iris.list

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import de.tum.informatics.www1.artemis.native_app.core.ui.ArtemisAppLayout
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.alert.DestructiveTextAlertDialog
import de.tum.informatics.www1.artemis.native_app.core.ui.alert.TextAlertDialog
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.EmptyListHint
import de.tum.informatics.www1.artemis.native_app.core.ui.common.NoSearchResults
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.tablet.LayoutAwareTwoColumnLayout
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.AdaptiveNavigationIcon
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.ui.date.DateFormats
import de.tum.informatics.www1.artemis.native_app.core.ui.getArtemisAppLayout
import de.tum.informatics.www1.artemis.native_app.core.ui.isTabletPortrait
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.R
import de.tum.informatics.www1.artemis.native_app.feature.iris.chat.IrisChatScreen
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisChatMode
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisSessionSummary
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.icon
import java.util.Date
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The chats of the user with Iris in a course. Large screens show the opened chat next to the list, phones open it
 * through [onOpenChat].
 *
 * @param initialSessionId a chat to open at once
 */
@Composable
fun IrisTab(
    modifier: Modifier = Modifier,
    courseId: Long,
    initialSessionId: Long? = null,
    collapsingContentState: CollapsingContentState,
    onOpenChat: (sessionId: Long, draft: String?) -> Unit,
    onOpenDestination: (IrisDestination) -> Unit,
    onOpenAiExperience: () -> Unit,
    scaffold: @Composable (searchConfiguration: CourseSearchConfiguration, content: @Composable () -> Unit) -> Unit,
    title: String
) {
    val viewModel = koinViewModel<IrisSessionListViewModel> { parametersOf(courseId) }
    val state by viewModel.state.collectAsState()
    val layout = getArtemisAppLayout()
    val isTablet = layout == ArtemisAppLayout.Tablet
    val isTabletPortrait = layout.isTabletPortrait

    var openedChat: Long? by rememberSaveable { mutableStateOf(null) }
    var openedChatDraft: String? by rememberSaveable { mutableStateOf(null) }
    var isSidebarOpen by rememberSaveable { mutableStateOf(true) }

    val openChat = { sessionId: Long, draft: String? ->
        if (isTablet) {
            if (isTabletPortrait && openedChat == null) isSidebarOpen = false
            openedChat = sessionId
            openedChatDraft = draft
        } else {
            onOpenChat(sessionId, draft)
        }
    }

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    LaunchedEffect(viewModel, isTablet) {
        viewModel.events.collect { event ->
            when (event) {
                is IrisSessionListEvent.OpenChat -> openChat(event.sessionId, null)
                is IrisSessionListEvent.Deleted -> if (openedChat == event.sessionId) openedChat = null
            }
        }
    }

    val isAiEnabled = state.aiSelection.orElse(null)?.isAiEnabled == true
    var isInitialChatPending by rememberSaveable { mutableStateOf(initialSessionId != null) }
    LaunchedEffect(isInitialChatPending, isAiEnabled) {
        // The list says why there are no chats without consent.
        if (isAiEnabled && isInitialChatPending && initialSessionId != null) {
            isInitialChatPending = false
            openChat(initialSessionId, null)
        }
    }

    val searchConfiguration = if (isAiEnabled) {
        CourseSearchConfiguration.Search(
            query = state.query,
            hint = stringResource(R.string.iris_search_hint),
            onUpdateQuery = viewModel::updateQuery
        )
    } else {
        CourseSearchConfiguration.DisabledSearch
    }

    val list: @Composable (Modifier) -> Unit = { listModifier ->
        IrisSessionList(
            modifier = listModifier,
            state = state,
            selectedSessionId = openedChat.takeIf { isTablet },
            collapsingContentState = collapsingContentState,
            onRefresh = { viewModel.refresh(isRequested = true) },
            onOpen = { openChat(it, null) },
            onCreate = viewModel::createChat,
            onDelete = viewModel::delete,
            onOpenAiExperience = onOpenAiExperience
        )
    }

    scaffold(searchConfiguration) {
        if (isTablet && isAiEnabled) {
            LayoutAwareTwoColumnLayout(
                modifier = modifier,
                isSidebarOpen = isSidebarOpen,
                onSidebarToggle = { isSidebarOpen = !isSidebarOpen },
                optionalColumn = list,
                priorityColumn = { chatModifier ->
                    val navigationIcon = @Composable {
                        AdaptiveNavigationIcon(onSidebarToggle = { isSidebarOpen = !isSidebarOpen })
                    }
                    when (val sessionId = openedChat) {
                        null -> Box(modifier = chatModifier.fillMaxSize()) {
                            navigationIcon()
                            Text(
                                modifier = Modifier.align(Alignment.Center),
                                text = stringResource(R.string.iris_no_chat_selected)
                            )
                        }

                        else -> key(sessionId) {
                            IrisChatScreen(
                                modifier = chatModifier,
                                courseId = courseId,
                                sessionId = sessionId,
                                draft = openedChatDraft,
                                navigationIcon = navigationIcon,
                                onOpenChat = openChat,
                                onOpenDestination = onOpenDestination,
                                onDeleted = {
                                    openedChat = null
                                    viewModel.refresh()
                                },
                                onTitleChange = { viewModel.refresh() }
                            )
                        }
                    }
                },
                title = title,
                searchConfiguration = searchConfiguration
            )
        } else {
            list(modifier)
        }
    }

    state.notice?.let { notice ->
        TextAlertDialog(
            title = null,
            text = stringResource(
                when (notice) {
                    IrisSessionListState.Notice.NotRefreshed -> R.string.iris_chats_failed
                    IrisSessionListState.Notice.NotDeleted -> R.string.iris_notice_not_deleted
                    IrisSessionListState.Notice.NoNewChat -> R.string.iris_notice_no_new_chat
                }
            ),
            confirmButtonText = stringResource(android.R.string.ok),
            dismissButtonText = null,
            onPressPositiveButton = viewModel::dismissNotice,
            onDismissRequest = viewModel::dismissNotice
        )
    }
}

@Composable
internal fun IrisSessionList(
    modifier: Modifier = Modifier,
    state: IrisSessionListState,
    selectedSessionId: Long?,
    collapsingContentState: CollapsingContentState,
    onRefresh: () -> Unit,
    onOpen: (Long) -> Unit,
    onCreate: () -> Unit,
    onDelete: (Long) -> Unit,
    onOpenAiExperience: () -> Unit
) {
    BasicDataStateUi(
        modifier = modifier.fillMaxSize(),
        dataState = state.aiSelection,
        loadingText = stringResource(R.string.iris_chats_loading),
        failureText = stringResource(R.string.iris_chats_failed),
        retryButtonText = stringResource(R.string.iris_try_again),
        isRefreshing = state.isRefreshing,
        onClickRetry = onRefresh
    ) { selection ->
        if (selection?.isAiEnabled != true) {
            ConsentHint(selection = selection, onOpenAiExperience = onOpenAiExperience)
            return@BasicDataStateUi
        }
        BasicDataStateUi(
            modifier = Modifier.fillMaxSize(),
            dataState = state.sessions,
            loadingText = stringResource(R.string.iris_chats_loading),
            failureText = stringResource(R.string.iris_chats_failed),
            retryButtonText = stringResource(R.string.iris_try_again),
            enablePullToRefresh = false,
            onClickRetry = onRefresh
        ) {
            Sessions(
                sessions = state.displayedSessions,
                query = state.query,
                selectedSessionId = selectedSessionId,
                collapsingContentState = collapsingContentState,
                onOpen = onOpen,
                onDelete = onDelete
            )
            NewChatButton(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .imePadding()
                    .padding(Spacings.FabPaddingValues),
                isCreating = state.isCreating,
                onClick = onCreate
            )
        }
    }
}

@Composable
private fun ConsentHint(selection: AiSelectionDecision?, onOpenAiExperience: () -> Unit) {
    // Scrolls, so that the text is complete with a large font.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        item {
            Image(
                modifier = Modifier.size(80.dp),
                painter = painterResource(R.drawable.iris_logo),
                contentDescription = null
            )
        }
        item {
            Text(
                text = stringResource(
                    if (selection == AiSelectionDecision.NoAi) R.string.iris_ai_declined else R.string.iris_ai_not_chosen
                ),
                textAlign = TextAlign.Center
            )
        }
        item {
            Button(onClick = onOpenAiExperience) {
                Text(stringResource(R.string.iris_open_ai_experience))
            }
        }
    }
}

@Composable
private fun NewChatButton(modifier: Modifier, isCreating: Boolean, onClick: () -> Unit) {
    FloatingActionButton(modifier = modifier, onClick = onClick) {
        if (isCreating) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp))
        } else {
            Icon(imageVector = Icons.Default.Add, contentDescription = stringResource(R.string.iris_new_chat))
        }
    }
}

@Composable
private fun Sessions(
    sessions: List<IrisSessionSummary>,
    query: String,
    selectedSessionId: Long?,
    collapsingContentState: CollapsingContentState,
    onOpen: (Long) -> Unit,
    onDelete: (Long) -> Unit
) {
    var sessionToDelete: Long? by rememberSaveable { mutableStateOf(null) }
    val groups = remember(sessions) { sessions.groupedByAge() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(collapsingContentState.nestedScrollConnection),
        contentPadding = PaddingValues(bottom = 88.dp)
    ) {
        if (sessions.isEmpty()) {
            // Part of the list, so that pulling to refresh still works.
            item {
                if (query.isBlank()) {
                    EmptyListHint(
                        modifier = Modifier.fillParentMaxSize(),
                        hint = stringResource(R.string.iris_no_chats),
                        secondaryHint = stringResource(R.string.iris_no_chats_description),
                        imageVector = Icons.AutoMirrored.Filled.Chat
                    )
                } else {
                    NoSearchResults(
                        modifier = Modifier.fillParentMaxSize(),
                        title = stringResource(R.string.iris_no_search_results),
                        details = stringResource(R.string.iris_no_search_results_details, query)
                    )
                }
            }
        }
        groups.forEach { (group, groupSessions) ->
            item(key = group) {
                Text(
                    modifier = Modifier
                        .padding(horizontal = Spacings.ScreenHorizontalSpacing)
                        .padding(top = 16.dp, bottom = 4.dp)
                        .semantics { heading() },
                    text = stringResource(group.title),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            items(items = groupSessions, key = { it.id }) { session ->
                SessionRow(
                    session = session,
                    isSelected = session.id == selectedSessionId,
                    onClick = { onOpen(session.id) },
                    onDelete = { sessionToDelete = session.id }
                )
            }
        }
    }

    sessionToDelete?.let { sessionId ->
        DeleteChatDialog(
            onConfirm = {
                sessionToDelete = null
                onDelete(sessionId)
            },
            onDismiss = { sessionToDelete = null }
        )
    }
}

@Composable
private fun SessionRow(
    session: IrisSessionSummary,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val title = session.title ?: stringResource(R.string.iris_new_chat)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .selectable(selected = isSelected, onClick = onClick)
            .padding(start = Spacings.ScreenHorizontalSpacing, top = 4.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = session.mode.icon, contentDescription = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            session.entityName?.takeIf { session.mode != IrisChatMode.Course }?.let { entityName ->
                Text(
                    text = entityName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = DateFormats.OnlyDate.format.format(Date(session.lastUsed.toEpochMilliseconds())),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onDelete) {
            Icon(
                imageVector = Icons.Default.Delete,
                contentDescription = stringResource(R.string.iris_delete_named_chat, title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun DeleteChatDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DestructiveTextAlertDialog(
        title = stringResource(R.string.iris_delete_chat),
        text = stringResource(R.string.iris_delete_chat_question),
        confirmButtonText = stringResource(R.string.iris_delete),
        dismissButtonText = stringResource(android.R.string.cancel),
        onPressPositiveButton = onConfirm,
        onDismissRequest = onDismiss
    )
}
