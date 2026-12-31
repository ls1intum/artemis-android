package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.isSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.ui.BuildConfig
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalLinkOpener
import de.tum.informatics.www1.artemis.native_app.core.ui.ShareText
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicSearchTextField
import de.tum.informatics.www1.artemis.native_app.core.ui.common.EmptyDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.AdaptiveNavigationIcon
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.ArtemisTopAppBar
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.innerShadow
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ArtemisWebLinks
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.ComponentColors
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.ChatListItem
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.MetisChatList
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.reply.autocomplete.LocalReplyAutoCompleteHintProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.ConversationDataStatusButton
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.isNewPostEnabled
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisFilter
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.common.ConversationIcon
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.humanReadableName
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.connection.NotConnectedBanner
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.localizedHumanReadableName
import io.github.fornewid.placeholder.material3.placeholder

private const val FILTER_EXERCISE = "exercise"
private const val FILTER_LECTURE = "lecture"

internal const val TEST_TAG_CONVERSATION_MORE_BUTTON = "TEST_TAG_CONVERSATION_MORE_BUTTON"

@Composable
internal fun ConversationChatListScreen(
    modifier: Modifier,
    viewModel: ConversationViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onClickViewPost: (StandalonePostId) -> Unit,
    onSidebarToggle: () -> Unit
) {
    ConversationChatListScreen(
        modifier = modifier,
        courseId = viewModel.courseId,
        conversationId = viewModel.conversationId,
        viewModel = viewModel,
        onNavigateBack = onNavigateBack,
        onNavigateToSettings = onNavigateToSettings,
        onClickViewPost = onClickViewPost,
        onSidebarToggle = onSidebarToggle
    )
}

@Composable
internal fun ConversationChatListScreen(
    modifier: Modifier,
    courseId: Long,
    conversationId: Long,
    viewModel: ConversationViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onClickViewPost: (StandalonePostId) -> Unit,
    onSidebarToggle: () -> Unit = {}
) {
    val query by viewModel.chatListUseCase.query.collectAsState()
    val filter by viewModel.chatListUseCase.filter.collectAsState()
    val clientId by viewModel.clientId.collectAsState()
    val conversationDataState by viewModel.latestUpdatedConversation.collectAsState()
    val conversationDataStatus by viewModel.conversationDataStatus.collectAsState()
    val isNotConnectedBannerVisible by viewModel.isNotConnectedBannerVisible.collectAsState()

    val chatListState: LazyListState = rememberLazyListState()

    val posts: LazyPagingItems<ChatListItem> =
        viewModel.chatListUseCase.postPagingData.collectAsLazyPagingItems()

    LaunchedEffect(courseId, conversationId) {
        chatListState.scrollToItem(0)
        viewModel.onCloseThread = null
    }

    ConversationChatListScreen(
        modifier = modifier,
        courseId = courseId,
        conversationId = conversationId,
        clientId = clientId,
        conversationDataState = conversationDataState,
        conversationDataStatus = conversationDataStatus,
        query = query,
        filter = filter,
        onNavigateBack = onNavigateBack,
        onNavigateToSettings = onNavigateToSettings,
        onUpdateFilter = viewModel.chatListUseCase::updateFilter,
        onUpdateQuery = viewModel.chatListUseCase::updateQuery,
        onRequestSoftReload = viewModel::onRequestReload,
        onSidebarToggle  = onSidebarToggle
    ) { padding ->
        val isNewPostEnabled = isNewPostEnabled(conversationDataState = conversationDataState)

        if (conversationDataState.isSuccess) {
            CompositionLocalProvider(LocalReplyAutoCompleteHintProvider provides viewModel.autoCompletionUseCase) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .padding(top = padding.calculateTopPadding())
                        .consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                ) {
                    NotConnectedBanner(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        visible = isNotConnectedBannerVisible
                    )

                    MetisChatList(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        viewModel = viewModel,
                        onClickViewPost = onClickViewPost,
                        isReplyEnabled = isNewPostEnabled,
                        state = chatListState,
                        posts = posts
                    )
                }
            }
        } else if (conversationDataState is DataState.Failure) {
            BasicDataStateUi(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                dataState = conversationDataState,
                enablePullToRefresh = false,
                onClickRetry = viewModel::onRequestReload
            ) {}
        }
    }
}

@Composable
fun ConversationChatListScreen(
    modifier: Modifier,
    courseId: Long,
    conversationId: Long,
    clientId: DataState<Long>,
    query: String,
    filter: MetisFilter,
    conversationDataStatus: DataStatus,
    conversationDataState: DataState<Conversation>,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onUpdateQuery: (String) -> Unit,
    onUpdateFilter: (MetisFilter) -> Unit,
    onRequestSoftReload: () -> Unit,
    onSidebarToggle: () -> Unit,
    content: @Composable (PaddingValues) -> Unit
) {
    var isSearchBarOpen by rememberSaveable(courseId, conversationId) { mutableStateOf(false) }
    var isInfoDropdownExpanded by remember { mutableStateOf(false) }
    var isFilterDropdownExpanded by remember { mutableStateOf(false) }

    val searchBarFocusRequester = remember { FocusRequester() }
    val conversation = conversationDataState.orNull()
    val context = LocalContext.current
    val artemisContext by LocalArtemisContextProvider.current.collectArtemisContextAsState()
    val hasExercise = conversation?.filterPredicate(FILTER_EXERCISE) == true
    val hasLecture = conversation?.filterPredicate(FILTER_LECTURE) == true

    val closeSearch = {
        isSearchBarOpen = false
        onUpdateQuery("")
    }

    BackHandler(isSearchBarOpen, closeSearch)

    Scaffold(
        modifier = modifier,
        topBar = {
            ArtemisTopAppBar(
                title = {
                    if (isSearchBarOpen) {
                        LaunchedEffect(Unit) {
                            searchBarFocusRequester.requestFocus()
                        }

                        BasicSearchTextField(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = 8.dp)
                                .innerShadow(
                                    offset = 2.dp,
                                    color = ComponentColors.ArtemisTopAppBar.searchBarShadow
                                ),
                            query = query,
                            updateQuery = onUpdateQuery,
                            hint = stringResource(id = R.string.metis_post_search_hint),
                            backgroundColor = MaterialTheme.colorScheme.background,
                            textStyle = MaterialTheme.typography.bodyMedium,
                            focusRequester = searchBarFocusRequester
                        )
                    } else {
                        EmptyDataStateUi(
                            dataState = conversationDataState,
                            otherwise = {
                                if (conversationDataState !is DataState.Failure) {
                                    Text("placeholder", Modifier.placeholder(true))
                                }
                            }
                        ) {
                            ConversationTitle(
                                conversation = it,
                                onClick = onNavigateToSettings
                            )
                        }
                    }
                },
                navigationIcon = {
                    AdaptiveNavigationIcon(
                        onSidebarToggle = onSidebarToggle,
                        onNavigateBack = {
                            if (isSearchBarOpen) {
                                closeSearch()
                            } else {
                                onNavigateBack()
                            }
                        }
                    )
                },
                actions = {
                    if (!isSearchBarOpen) {
                        if (BuildConfig.DEBUG && !LocalInspectionMode.current) {
                            ConversationDataStatusButton(
                                dataStatus = conversationDataStatus,
                                onRequestSoftReload = onRequestSoftReload
                            )
                        }

                        IconButton(onClick = { isSearchBarOpen = true }) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                tint = MaterialTheme.colorScheme.primary,
                                contentDescription = stringResource(id = R.string.conversation_search_messages)
                            )
                        }

                        IconButton(
                            modifier = Modifier.testTag(TEST_TAG_CONVERSATION_MORE_BUTTON),
                            onClick = {
                                isInfoDropdownExpanded = true
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                tint = MaterialTheme.colorScheme.primary,
                                contentDescription = stringResource(id = R.string.conversation_more_options)
                            )

                            InfoDropdownMenu(
                                isInfoDropdownExpanded = isInfoDropdownExpanded,
                                hasExercise = hasExercise,
                                hasLecture = hasLecture,
                                courseId = courseId,
                                serverUrl = artemisContext.serverUrl,
                                conversation = conversation ?: return@IconButton,
                                onDismissRequest = { isInfoDropdownExpanded = false },
                                onShareLink = { text -> ShareText.share(context, text) },
                                onOpenFilterDropdown = { isFilterDropdownExpanded = true },
                                onNavigateToSettings = onNavigateToSettings
                            )

                            FilterDropdownMenu(
                                isFilterDropdownExpanded = isFilterDropdownExpanded,
                                filter = filter,
                                clientId = clientId,
                                onFilterSelected = onUpdateFilter,
                                onDismissRequest = { isFilterDropdownExpanded = false }
                            )
                        }
                    }
                }
            )
        },
        content = content
    )
}


@Composable
private fun ConversationTitle(
    modifier: Modifier = Modifier,
    conversation: Conversation,
    onClick: () -> Unit
) {
    Row(
        modifier = modifier.clickable { onClick() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ConversationIcon(
            conversation = conversation,
            showDialogOnOneToOneChatClick = true
        )

        Spacer(Modifier.width(8.dp))

        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = conversation.localizedHumanReadableName(),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium
                )

                Icon(
                    modifier = Modifier.size(20.dp),
                    imageVector = Icons.Default.ChevronRight,
                    contentDescription = null,
                )
            }

            if (conversation !is OneToOneChat) {
                Text(
                    text = pluralStringResource(
                        id = R.plurals.conversation_name_member_count,
                        count = conversation.numberOfMembers,
                        conversation.numberOfMembers
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun InfoDropdownMenu(
    isInfoDropdownExpanded: Boolean,
    hasExercise: Boolean,
    hasLecture: Boolean,
    courseId: Long,
    serverUrl: String,
    conversation: Conversation,
    onDismissRequest: () -> Unit,
    onShareLink: (text: String) -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenFilterDropdown: () -> Unit,
) {
    val isParameterCombinationIllegal = hasExercise && hasLecture
    require(!isParameterCombinationIllegal)

    val localLinkOpener = LocalLinkOpener.current
    val (stringResource, referenceType) = when {
        hasExercise -> stringResource(R.string.conversation_go_to_exercise) to "exercises"
        hasLecture -> stringResource(R.string.conversation_go_to_lecture) to "lectures"
        else -> "" to null
    }

    DropdownMenu(
        expanded = isInfoDropdownExpanded,
        onDismissRequest = onDismissRequest
    ) {
        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Outlined.Info,
                    contentDescription = null
                )
            },
            text = { Text(text = stringResource(R.string.conversation_details_title)) },
            onClick = {
                onDismissRequest()
                onNavigateToSettings()
            }
        )

        if (serverUrl.isNotBlank()) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Share,
                        contentDescription = null
                    )
                },
                text = { Text(text = stringResource(R.string.conversation_share_link)) },
                onClick = {
                    onDismissRequest()
                    val name = if (conversation is ChannelChat) {
                        conversation.name.takeIf { it.isNotBlank() }?.let { "#$it" }
                    } else {
                        conversation.humanReadableName
                    }
                    val webLink = ArtemisWebLinks.conversation(serverUrl, courseId, conversation.id)
                    onShareLink(ShareText.titleWithLink(name, webLink))
                }
            )
        }

        referenceType?.let { referenceType ->
            val channel = conversation as ChannelChat
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        painter = painterResource(id = R.drawable.open),
                        contentDescription = null
                    )
                },
                text = { Text(text = stringResource) },
                onClick = {
                    localLinkOpener.openLink("artemis://courses/${courseId}/${referenceType}/${channel.subTypeReferenceId}")
                }
            )

            HorizontalDivider()
        }

        DropdownMenuItem(
            leadingIcon = {
                Icon(
                    imageVector = Icons.Default.FilterList,
                    contentDescription = null
                )
            },
            text = { Text(text = stringResource(R.string.conversation_filter_messages)) },
            onClick = {
                onDismissRequest()
                onOpenFilterDropdown()
            }
        )
    }
}


@Composable
fun FilterDropdownMenu(
    isFilterDropdownExpanded: Boolean,
    filter: MetisFilter,
    clientId: DataState<Long>,
    onDismissRequest: () -> Unit,
    onFilterSelected: (MetisFilter) -> Unit
) {
    val icon = @Composable {
        Icon(
            imageVector = Icons.Default.Check,
            contentDescription = null
        )
    }

    DropdownMenu(
        expanded = isFilterDropdownExpanded,
        onDismissRequest = onDismissRequest
    ) {
        DropdownMenuItem(
            trailingIcon = if (filter is MetisFilter.All) icon else null,
            text = { Text(text = stringResource(R.string.conversation_filter_messages_all)) },
            onClick = { onFilterSelected(MetisFilter.All) }
        )

        DropdownMenuItem(
            trailingIcon = if (filter is MetisFilter.Unresolved) icon else null,
            text = { Text(text = stringResource(R.string.conversation_filter_messages_unresolved)) },
            onClick = { onFilterSelected(MetisFilter.Unresolved) }
        )

        clientId.orNull()?.let {
            DropdownMenuItem(
                trailingIcon = if (filter == MetisFilter.CreatedByClient(it)) icon else null,
                text = { Text(text = stringResource(R.string.conversation_filter_messages_own)) },
                onClick = { onFilterSelected(MetisFilter.CreatedByClient(it)) }
            )
        }

        DropdownMenuItem(
            trailingIcon = if (filter is MetisFilter.WithReaction) icon else null,
            text = { Text(text = stringResource(R.string.conversation_filter_messages_reacted)) },
            onClick = { onFilterSelected(MetisFilter.WithReaction) }
        )

        DropdownMenuItem(
            trailingIcon = if (filter is MetisFilter.Pinned) icon else null,
            text = { Text(text = stringResource(R.string.conversation_filter_messages_pinned)) },
            onClick = { onFilterSelected(MetisFilter.Pinned) }
        )
    }
}