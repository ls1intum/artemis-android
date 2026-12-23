package de.tum.informatics.www1.artemis.native_app.android.ui.share_picker

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import de.tum.informatics.www1.artemis.native_app.android.R
import de.tum.informatics.www1.artemis.native_app.android.ui.navigateToContinuationAfterLogin
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CompactCourseItem
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.util.CourseUtil
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ArtemisDeeplink
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.getWindowSizeClass
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.navigateToDashboard
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.share_picker.SharePickerCoursesViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.SharePickerConversationList
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.SharePickerConversationsViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.SharePickerRequestViewModel
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

/**
 * The picker of one share to the app itself, see ShareToConversationIntake: first the course, then the conversation.
 * Both steps share the [SharePickerRequestViewModel] of the graph.
 */
@Serializable
data class SharePickerGraph(val requestId: String)

@Serializable
data class SharePickerCourses(val requestId: String)

@Serializable
data class SharePickerConversations(val requestId: String, val courseId: Long)

private const val SHARE_PICKER_HOST = "share-picker"

fun NavGraphBuilder.sharePicker(navController: NavController) {
    navigation<SharePickerGraph>(startDestination = SharePickerCourses::class) {
        composable<SharePickerCourses>(deepLinks = CommunicationDeeplinks.ToSharePicker.generateLinks()) { entry ->
            val route = entry.toRoute<SharePickerCourses>()
            val requestViewModel = requestViewModel(navController, entry, route.requestId)
            val coursesViewModel: SharePickerCoursesViewModel = koinViewModel()
            val state by requestViewModel.state.collectAsState()
            val courses by coursesViewModel.courses.collectAsState()

            SharePickerEffects(navController, entry, requestViewModel, state)
            // Closing the picker on its first step drops the share.
            BackHandler(onBack = requestViewModel::discard)

            SharePickerCoursesScreen(
                state = state,
                courses = courses,
                onClose = requestViewModel::discard,
                onClickRetry = coursesViewModel::onRequestReload,
                onPickCourse = { courseId -> navController.navigate(SharePickerConversations(route.requestId, courseId)) }
            )
        }

        composable<SharePickerConversations> { entry ->
            val route = entry.toRoute<SharePickerConversations>()
            val requestViewModel = requestViewModel(navController, entry, route.requestId)
            val conversationsViewModel: SharePickerConversationsViewModel = koinViewModel { parametersOf(route.courseId) }
            val state by requestViewModel.state.collectAsState()
            val conversations by conversationsViewModel.conversations.collectAsState()
            val query by conversationsViewModel.query.collectAsState()

            SharePickerEffects(navController, entry, requestViewModel, state)

            SharePickerScaffold(
                navigationIcon = { NavigationBackButton(onNavigateBack = { navController.popBackStack() }) },
                onClose = requestViewModel::discard,
                state = state
            ) {
                SharePickerConversationList(
                    modifier = Modifier.fillMaxSize(),
                    conversations = conversations,
                    query = query,
                    onUpdateQuery = conversationsViewModel::onUpdateQuery,
                    fullConversationId = (state as? SharePickerRequestViewModel.State.Picking)?.fullConversationIdIn(route.courseId),
                    onClickRetry = conversationsViewModel::onRequestReload,
                    onClickConversation = { conversation -> requestViewModel.assign(route.courseId, conversation.id) }
                )
            }
        }
    }
}

/**
 * The view model of the request, kept by the graph, so that both steps share it.
 */
@Composable
private fun requestViewModel(navController: NavController, entry: NavBackStackEntry, requestId: String): SharePickerRequestViewModel {
    val graphEntry = remember(entry) { navController.getBackStackEntry(entry.destination.parent!!.id) }
    return koinViewModel(viewModelStoreOwner = graphEntry) { parametersOf(requestId) }
}

/**
 * Leaves the picker or opens the picked conversation, once, and only from the step that is shown.
 */
@Composable
private fun SharePickerEffects(
    navController: NavController,
    entry: NavBackStackEntry,
    requestViewModel: SharePickerRequestViewModel,
    state: SharePickerRequestViewModel.State
) {
    LaunchedEffect(state) {
        if (navController.currentBackStackEntry?.id != entry.id) return@LaunchedEffect
        when (state) {
            SharePickerRequestViewModel.State.Left -> navController.leaveSharePicker()
            is SharePickerRequestViewModel.State.Assigned -> {
                requestViewModel.onNavigated()
                navController.openSharedConversation(state.courseId, state.conversationId)
            }

            else -> Unit
        }
    }
}

@Composable
private fun SharePickerCoursesScreen(
    state: SharePickerRequestViewModel.State,
    courses: DataState<List<CourseWithScore>>,
    onClose: () -> Unit,
    onClickRetry: () -> Unit,
    onPickCourse: (Long) -> Unit
) {
    SharePickerScaffold(
        navigationIcon = { SharePickerCloseButton(onClose = onClose) },
        onClose = onClose,
        state = state
    ) {
        BasicDataStateUi(
            modifier = Modifier.fillMaxSize(),
            dataState = courses,
            enablePullToRefresh = false,
            onClickRetry = onClickRetry
        ) { loaded ->
            if (loaded.isEmpty()) {
                CenteredText(stringResource(id = R.string.share_picker_no_courses))
            } else {
                LazyVerticalGrid(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                        .consumeWindowInsets(WindowInsets.navigationBars),
                    columns = GridCells.Fixed(CourseUtil.computeCourseColumnCount(getWindowSizeClass())),
                    verticalArrangement = Arrangement.spacedBy(Spacings.CourseItem.compactGridSpacing),
                    horizontalArrangement = Arrangement.spacedBy(Spacings.CourseItem.compactGridSpacing),
                    contentPadding = Spacings.calculateEndOfPagePaddingValues()
                ) {
                    items(loaded, key = { it.course.id ?: 0L }) { courseWithScore ->
                        CompactCourseItem(
                            modifier = Modifier.fillMaxWidth(),
                            course = courseWithScore.course,
                            onClick = { courseWithScore.course.id?.let(onPickCourse) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Shows [content] while the user picks. An expired share says so, nothing is shown while the picker leaves.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SharePickerScaffold(
    navigationIcon: @Composable () -> Unit,
    onClose: () -> Unit,
    state: SharePickerRequestViewModel.State,
    content: @Composable () -> Unit
) {
    val isExpired = state == SharePickerRequestViewModel.State.Expired
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.share_picker_title)) },
                navigationIcon = {
                    if (isExpired) {
                        SharePickerCloseButton(onClose = onClose)
                    } else {
                        navigationIcon()
                    }
                }
            )
        }
    ) { padding ->
        Box(modifier = Modifier
            .fillMaxSize()
            .padding(padding)) {
            when (state) {
                is SharePickerRequestViewModel.State.Picking,
                SharePickerRequestViewModel.State.Assigning -> content()

                SharePickerRequestViewModel.State.Expired -> CenteredText(stringResource(id = R.string.share_picker_expired))
                else -> Unit
            }
        }
    }
}

@Composable
private fun SharePickerCloseButton(onClose: () -> Unit) {
    IconButton(onClick = onClose) {
        Icon(imageVector = Icons.Default.Close, contentDescription = stringResource(id = R.string.share_picker_close))
    }
}

@Composable
private fun CenteredText(text: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * Opens the picker of a link of [CommunicationDeeplinks.ToSharePicker] while the app runs. The picker of the request
 * that is open already stays as it is, on either step, and comes back if other screens lie above it. The picker of
 * another waiting request replaces it. A link without a request, or of a request that does not wait, changes nothing
 * while a picker is open, as any app can launch the link.
 * @param isWaiting whether the request of the link waits for its picker, see PendingConversationShares.isWaiting.
 * @return false if [uri] is no link of the picker, true if it was handled, even if it opened nothing.
 */
internal fun NavController.navigateToSharePicker(uri: Uri, isWaiting: (requestId: String) -> Boolean): Boolean {
    if (uri.scheme != ArtemisDeeplink.IN_APP_HOST.substringBefore(':') || uri.host != SHARE_PICKER_HOST) return false

    val shownRequestId = try {
        getBackStackEntry<SharePickerCourses>().toRoute<SharePickerCourses>().requestId
    } catch (_: IllegalArgumentException) {
        null
    }
    val requestId = uri.getQueryParameter("request")
    if (shownRequestId != null && (requestId == null || !isWaiting(requestId))) return true
    if (shownRequestId != null && shownRequestId == requestId) {
        if (currentDestination?.parent?.hasRoute<SharePickerGraph>() != true) showLastStepOfSharePicker()
        return true
    }
    if (shownRequestId != null) {
        popBackStack<SharePickerGraph>(inclusive = true)
        if (currentDestination == null) navigateToDashboard {}
    }

    try {
        navigate(uri)
    } catch (_: IllegalArgumentException) {
        // A link without a request matches no destination.
    }
    return true
}

/**
 * Pops the screens above the picker, e.g. a conversation opened from a notification, so that its last step is shown.
 */
private fun NavController.showLastStepOfSharePicker() {
    val hasConversationStep = try {
        getBackStackEntry<SharePickerConversations>()
        true
    } catch (_: IllegalArgumentException) {
        false
    }
    if (hasConversationStep) {
        popBackStack<SharePickerConversations>(inclusive = false)
    } else {
        popBackStack<SharePickerCourses>(inclusive = false)
    }
}

/**
 * Removes the picker and returns to the screen below it, the dashboard if there is none, e.g. after a cold start.
 */
internal fun NavController.leaveSharePicker() {
    popBackStack<SharePickerGraph>(inclusive = true)
    if (currentDestination == null) {
        navigateToDashboard {
            popUpTo(graph.id) {
                inclusive = true
            }
        }
    }
}

/**
 * Replaces the picker with the conversation that the share was assigned to, whose draft takes the share.
 */
internal fun NavController.openSharedConversation(courseId: Long, conversationId: Long) {
    val link = CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, conversationId)
    popBackStack<SharePickerGraph>(inclusive = true)
    if (currentDestination == null) {
        navigateToContinuationAfterLogin(link)
    } else {
        navigate(link.toUri())
    }
}
