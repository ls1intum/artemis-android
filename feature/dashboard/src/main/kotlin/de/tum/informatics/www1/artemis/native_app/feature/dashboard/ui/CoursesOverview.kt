package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import de.tum.informatics.www1.artemis.native_app.core.common.Feature
import de.tum.informatics.www1.artemis.native_app.core.common.FeatureAvailability
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicSearchTextField
import de.tum.informatics.www1.artemis.native_app.core.ui.common.NoSearchResults
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.OnTrueLaunchedEffect
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.BuildConfig
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.R
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.BetaHintService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.SurveyHintService
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultTarget
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchScope
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.GlobalSearchSection
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchConfiguration
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

internal const val TEST_TAG_COURSE_LIST = "TEST_TAG_COURSE_LIST"

internal fun testTagForCourse(courseId: Long) = "Course$courseId"

@Serializable
data object DashboardScreenRoute

fun NavController.navigateToDashboard(builder: NavOptionsBuilder.() -> Unit) {
    navigate(DashboardScreenRoute, builder)
}

fun NavGraphBuilder.dashboard(
    onOpenSettings: () -> Unit,
    onClickRegisterForCourse: () -> Unit,
    onViewCourse: (courseId: Long) -> Unit,
    onNavigateToSearchResult: (SearchResultTarget) -> Unit
) {
    animatedComposable<DashboardScreenRoute> {
        val artemisContextProvider = LocalArtemisContextProvider.current
        LaunchedEffect(true) {
            artemisContextProvider.clearCourseId()
        }

        CoursesOverview(
            modifier = Modifier.fillMaxSize(),
            viewModel = koinViewModel(),
            onOpenSettings = onOpenSettings,
            onClickRegisterForCourse = onClickRegisterForCourse,
            onViewCourse = onViewCourse,
            onNavigateToSearchResult = onNavigateToSearchResult
        )
    }
}

/**
 * Displays the Course Overview screen.
 * Uses Scaffold to display a Material Design TopAppBar.
 */
@Composable
internal fun CoursesOverview(
    modifier: Modifier,
    viewModel: CourseOverviewViewModel,
    onOpenSettings: () -> Unit,
    onClickRegisterForCourse: () -> Unit,
    onViewCourse: (courseId: Long) -> Unit,
    onNavigateToSearchResult: (SearchResultTarget) -> Unit,
    isBeta: Boolean = BuildConfig.isBeta,
    betaHintService: BetaHintService = koinInject(),
    surveyHintService: SurveyHintService = koinInject()
) {
    val scope = rememberCoroutineScope()

    val coursesDataState by viewModel.dashboard.collectAsState()
    val query by viewModel.query.collectAsState()
    val sorting by viewModel.sorting.collectAsState()
    // Read from the flow, so that the search appears when the feature toggles arrive after the dashboard is shown.
    val features by FeatureAvailability.availableFeaturesFlow.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.refreshFailed.collect {
            Toast.makeText(context, R.string.courses_refresh_failure, Toast.LENGTH_LONG).show()
        }
    }

    CoursesOverview(
        coursesDataState = coursesDataState,
        isRefreshing = isRefreshing,
        sorting = sorting,
        query = query,
        modifier = modifier,
        isBeta = isBeta,
        onClickRegisterForCourse = onClickRegisterForCourse,
        onOpenSettings = onOpenSettings,
        betaHintService = betaHintService,
        surveyHintService = surveyHintService,
        onUpdateQuery = viewModel::onUpdateQuery,
        onUpdateSorting = viewModel::onUpdateSorting,
        onRequestReloadDashboard = viewModel::onRequestReload,
        onViewCourse = {
            scope.launch {
                viewModel.onCourseAccessed(it)
            }
            onViewCourse(it)
        },
        isGlobalSearchAvailable = Feature.GlobalSearch.rawValue in features,
        globalSearch = { modifier ->
            DashboardGlobalSearch(
                modifier = modifier,
                query = query,
                onClickResult = onNavigateToSearchResult
            )
        }
    )
}

/**
 * The global search across all courses above the course list, as the iOS app shows it: at most three results.
 */
@Composable
private fun DashboardGlobalSearch(
    modifier: Modifier,
    query: String,
    onClickResult: (SearchResultTarget) -> Unit
) {
    val searchViewModel: SearchViewModel = koinViewModel(key = "dashboard-global-search") {
        parametersOf(
            SearchConfiguration(
                courseId = null,
                defaultScope = SearchScope.Global,
                limitResults = DASHBOARD_SEARCH_RESULT_LIMIT
            )
        )
    }

    // The dashboard's search field drives this search, so forward its text before the search starts.
    LaunchedEffect(query) {
        searchViewModel.onUpdateQuery(query)
    }

    GlobalSearchSection(
        modifier = modifier,
        viewModel = searchViewModel,
        onClickResult = onClickResult
    )
}

private const val DASHBOARD_SEARCH_RESULT_LIMIT = 3

@Composable
fun CoursesOverview(
    modifier: Modifier,
    coursesDataState: DataState<Dashboard>,
    isRefreshing: Boolean = coursesDataState is DataState.Loading,
    sorting: CourseSorting,
    query: String,
    isBeta: Boolean,
    surveyHintService: SurveyHintService,
    betaHintService: BetaHintService,
    onOpenSettings: () -> Unit,
    onViewCourse: (courseId: Long) -> Unit,
    onClickRegisterForCourse: () -> Unit,
    onUpdateQuery: (String) -> Unit,
    onUpdateSorting: (CourseSorting) -> Unit,
    onRequestReloadDashboard: () -> Unit,
    isGlobalSearchAvailable: Boolean = false,
    globalSearch: @Composable (Modifier) -> Unit = {},
) {
    val scope = rememberCoroutineScope()

    val shouldDisplayBetaDialog by betaHintService.shouldShowBetaHint.collectAsState(initial = false)
    var displayBetaDialog by rememberSaveable { mutableStateOf(false) }


    val courseListState = rememberLazyGridState()
    // Null until the user searches or sorts, the list state itself restores the position when the user returns.
    var lastIndex by remember { mutableStateOf<Int?>(null) }
    var lastOffset by remember { mutableIntStateOf(0) }

    var isSearchFocused by remember { mutableStateOf(false) }
    // Like the iOS app: the global search shows while the search field has text or focus.
    val showGlobalSearch = isGlobalSearchAvailable && (query.isNotEmpty() || isSearchFocused)
    // The list would keep its first course in place and the search above it out of view. With its own state it starts at
    // the top, and the courses are where they were once the search closes.
    val visibleListState = if (showGlobalSearch) rememberLazyGridState() else courseListState

    // The search field keeps its focus when the keyboard closes, so without this the search could not be closed.
    val focusManager = LocalFocusManager.current
    BackHandler(enabled = showGlobalSearch) {
        onUpdateQuery("")
        focusManager.clearFocus()
    }

    // Trigger the dialog if service sets value to true
    OnTrueLaunchedEffect(shouldDisplayBetaDialog) {
        displayBetaDialog = true
    }

    LaunchedEffect(sorting, query) {
        lastIndex?.let { courseListState.scrollToItem(it, lastOffset) }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            modifier = Modifier.weight(1f, fill = false),
                            text = stringResource(id = R.string.course_overview_title),
                            maxLines = 1
                        )

                        if (isBeta) {
                            Text(
                                modifier = Modifier
                                    .border(
                                        1.dp,
                                        color = MaterialTheme.colorScheme.outline,
                                        shape = RoundedCornerShape(percent = 50)
                                    )
                                    .padding(horizontal = 8.dp),
                                text = stringResource(id = R.string.dashboard_title_beta),
                                color = MaterialTheme.colorScheme.outline,
                                maxLines = 1
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onClickRegisterForCourse) {
                        Icon(
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.primary,
                            painter = painterResource(id = de.tum.informatics.www1.artemis.native_app.core.ui.R.drawable.enroll),
                            contentDescription = stringResource(id = R.string.course_overview_action_register)
                        )
                    }

                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            modifier = Modifier.size(23.dp),
                            painter = painterResource(id = R.drawable.settings),
                            contentDescription = stringResource(id = R.string.course_overview_action_settings),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(top = padding.calculateTopPadding())
                .consumeWindowInsets(WindowInsets.systemBars.only(WindowInsetsSides.Top))
        ) {
            SurveyHint(
                modifier = Modifier
                    .padding(vertical = 8.dp, horizontal = Spacings.ScreenHorizontalSpacing)
                    .fillMaxWidth(),
                surveyHintService = surveyHintService
            )

            SearchAndOrderRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isSearchFocused = it.hasFocus },
                query = query,
                sorting = sorting,
                onUpdateQuery = onUpdateQuery,
                onUpdateSorting = onUpdateSorting,
                captureListPosition = {
                    lastIndex = courseListState.firstVisibleItemIndex
                    lastOffset = courseListState.firstVisibleItemScrollOffset
                }
            )

            BasicDataStateUi(
                modifier = Modifier.fillMaxSize(),
                dataState = coursesDataState,
                loadingText = stringResource(id = R.string.courses_loading_loading),
                failureText = stringResource(id = R.string.courses_loading_failure),
                retryButtonText = stringResource(id = R.string.courses_loading_try_again),
                isRefreshing = isRefreshing,
                onClickRetry = onRequestReloadDashboard,
            ) { dashboard: Dashboard ->
                if (dashboard.courses.isEmpty() && dashboard.recentCourses.isEmpty() && !showGlobalSearch) {
                    if (query.isNotBlank()) {
                        NoSearchResults(
                            modifier = Modifier.fillMaxSize(),
                            title = stringResource(id = R.string.course_overview_no_search_results),
                            details = stringResource(
                                id = R.string.course_overview_no_search_results_details,
                                query
                            )
                        )
                        return@BasicDataStateUi
                    }

                    DashboardEmpty(
                        modifier = Modifier.fillMaxSize(),
                        onClickSignup = onClickRegisterForCourse
                    )
                    return@BasicDataStateUi
                }

                CourseList(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = Spacings.ScreenHorizontalSpacing)
                        .testTag(TEST_TAG_COURSE_LIST),
                    courseListState = visibleListState,
                    courses = dashboard.courses,
                    recentCourses = dashboard.recentCourses,
                    onClickOnCourse = { course ->
                        onViewCourse(course.id ?: 0L)
                    },
                    header = if (showGlobalSearch) {
                        {
                            globalSearch(
                                Modifier
                                    .fillMaxWidth()
                                    .background(
                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                        shape = RoundedCornerShape(16.dp)
                                    )
                                    .padding(Spacings.ScreenHorizontalSpacing)
                            )
                        }
                    } else {
                        null
                    }
                )
            }
        }
    }

    if (displayBetaDialog) {
        BetaHintDialog { dismissPermanently ->
            if (dismissPermanently) {
                scope.launch {
                    betaHintService.dismissBetaHintPermanently()
                    displayBetaDialog = false
                }
            } else {
                displayBetaDialog = false
            }
        }
    }
}

@Composable
private fun SearchAndOrderRow(
    modifier: Modifier,
    query: String,
    sorting: CourseSorting,
    onUpdateQuery: (String) -> Unit,
    onUpdateSorting: (CourseSorting) -> Unit,
    captureListPosition: () -> Unit
) {
    Row(
        modifier = modifier
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BasicSearchTextField(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            hint = stringResource(id = R.string.course_overview_search_courses_hint),
            query = query,
            updateQuery = {
                if (query.isBlank()) captureListPosition()
                onUpdateQuery(it)
            },
        )

        IconButton(
            modifier = Modifier
                .size(48.dp),
            onClick = {
                val newSorting = if (sorting == CourseSorting.ALPHABETICAL_ASCENDING) {
                    CourseSorting.ALPHABETICAL_DESCENDING
                } else {
                    CourseSorting.ALPHABETICAL_ASCENDING
                }
                captureListPosition()
                onUpdateSorting(newSorting)
            }
        ) {
            Icon(
                modifier = Modifier.size(24.dp),
                painter = if (sorting == CourseSorting.ALPHABETICAL_ASCENDING) painterResource(id = R.drawable.alphabetical_sorting_descending) else painterResource(id = R.drawable.alphabetical_sorting_ascending),
                contentDescription = stringResource(
                    id = if (sorting == CourseSorting.ALPHABETICAL_ASCENDING) {
                        R.string.course_overview_action_sort_ascending
                    } else {
                        R.string.course_overview_action_sort_descending
                    }
                ),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun DashboardEmpty(modifier: Modifier, onClickSignup: () -> Unit) {
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(id = R.string.courses_empty_text),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )

            Button(onClick = onClickSignup) {
                Text(text = stringResource(id = R.string.courses_empty_register_now_button))
            }
        }
    }
}