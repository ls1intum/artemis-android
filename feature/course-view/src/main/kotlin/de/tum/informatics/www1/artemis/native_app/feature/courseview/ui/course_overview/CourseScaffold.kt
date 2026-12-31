package de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.ListAlt
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.Feature
import de.tum.informatics.www1.artemis.native_app.core.common.FeatureAvailability
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.isSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.ui.ArtemisAppLayout
import de.tum.informatics.www1.artemis.native_app.core.ui.ShareText
import de.tum.informatics.www1.artemis.native_app.core.ui.Spacings
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.ArtemisSearchTopAppBar
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.ArtemisTopAppBar
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NavigationBackButton
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ArtemisWebLinks
import de.tum.informatics.www1.artemis.native_app.core.ui.getArtemisAppLayout
import de.tum.informatics.www1.artemis.native_app.feature.courseview.R
import io.github.fornewid.placeholder.material3.placeholder
import de.tum.informatics.www1.artemis.native_app.core.ui.compose.NotificationButton
import de.tum.informatics.www1.artemis.native_app.core.ui.R as UiR

@Composable
internal fun CourseScaffold(
    modifier: Modifier = Modifier,
    courseDataState: DataState<Course>,
    serverUrl: String,
    courseId: Long,
    isRefreshing: Boolean = courseDataState is DataState.Loading,
    isCourseTabSelected: (CourseTab) -> Boolean,
    searchConfiguration: CourseSearchConfiguration,
    collapsingContentState: CollapsingContentState,
    updateSelectedCourseTab: (CourseTab) -> Unit,
    onNavigateBack: () -> Unit,
    onReloadCourse: () -> Unit,
    onNavigateNotificationSection: () -> Unit,
    content: @Composable () -> Unit
) {
    val layout = getArtemisAppLayout()
    Scaffold(
        modifier = modifier,
        topBar = {
            if (layout == ArtemisAppLayout.Phone) {
                CourseTopAppBar(
                    courseDataState = courseDataState,
                    serverUrl = serverUrl,
                    courseId = courseId,
                    searchConfiguration = searchConfiguration,
                    collapsingContentState = collapsingContentState,
                    onNavigateBack = onNavigateBack,
                    onNavigateNotificationSection = onNavigateNotificationSection
                )
            } else {
                CourseTabletNavigation(
                    courseDataState = courseDataState,
                    serverUrl = serverUrl,
                    courseId = courseId,
                    isSelected = isCourseTabSelected,
                    onUpdateSelectedTab = updateSelectedCourseTab,
                    onNavigateBack = onNavigateBack,
                    onNavigateNotificationSection = onNavigateNotificationSection
                )
            }
        },
        bottomBar = {
            if (layout == ArtemisAppLayout.Phone) {
                BottomNavigationBar(
                    courseDataState = courseDataState,
                    isSelected = isCourseTabSelected,
                    onUpdateSelectedTab = updateSelectedCourseTab
                )
            }
        }
    ) { padding ->
        BasicDataStateUi(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .consumeWindowInsets(padding)
                .systemBarsPadding(),           // This line is needed due to https://stackoverflow.com/a/74545344/13366254
            dataState = courseDataState,
            loadingText = stringResource(id = R.string.course_ui_loading_course_loading),
            failureText = stringResource(id = R.string.course_ui_loading_course_failed),
            retryButtonText = stringResource(id = R.string.course_ui_loading_course_try_again),
            isRefreshing = isRefreshing,
            onClickRetry = onReloadCourse
        ) {
            content()
        }
    }
}


@Composable
private fun CourseTopAppBar(
    courseDataState: DataState<Course>,
    serverUrl: String,
    courseId: Long,
    searchConfiguration: CourseSearchConfiguration,
    collapsingContentState: CollapsingContentState,
    onNavigateBack: () -> Unit,
    onNavigateNotificationSection: () -> Unit
) {
    val courseTitle = courseDataState.bind<String?> { it.title }.orElse(null)
    var lineCount by remember { mutableIntStateOf(1) }
    val title = @Composable {
        Text(
            modifier = Modifier.placeholder(visible = !courseDataState.isSuccess),
            text = courseTitle.orEmpty(),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { lineCount = it.lineCount }
        )
    }

    if (searchConfiguration is CourseSearchConfiguration.Search) {
        ArtemisSearchTopAppBar(
            title = title,
            searchBarHint = searchConfiguration.hint,
            query = searchConfiguration.query,
            collapsingContentState = collapsingContentState,
            lineCount = lineCount,
            updateQuery = searchConfiguration.onUpdateQuery,
            navigationIcon = { NavigationBackButton(onNavigateBack) },
            notificationIcon = {
                CourseShareButton(courseDataState, serverUrl, courseId)
                NotificationButton (onNavigateNotificationSection)
            }
        )
    } else {
        ArtemisTopAppBar(
            title = title,
            navigationIcon = { NavigationBackButton(onNavigateBack) },
            actions = { CourseShareButton(courseDataState, serverUrl, courseId) }
        )
    }
}

/**
 * Shares the title and the web link of the course, shown once the course and the server url are loaded.
 */
@Composable
internal fun CourseShareButton(
    courseDataState: DataState<Course>,
    serverUrl: String,
    courseId: Long
) {
    val context = LocalContext.current
    val course = courseDataState.orNull()
    if (course == null || serverUrl.isBlank()) return

    IconButton(
        onClick = {
            val webLink = ArtemisWebLinks.course(serverUrl, courseId)
            ShareText.share(context, ShareText.titleWithLink(course.title, webLink))
        }
    ) {
        Icon(
            imageVector = Icons.Default.Share,
            contentDescription = stringResource(id = UiR.string.share_course),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}


/** The space which [NavigationBar] leaves between two tabs. */
private val TabSpacing = 8.dp

@Composable
private fun BottomNavigationBar(
    courseDataState: DataState<Course>,
    isSelected: (CourseTab) -> Boolean,
    onUpdateSelectedTab: (CourseTab) -> Unit
) {
    val navItems = getNavigationItems(courseDataState)

    Surface(
        shadowElevation = Spacings.AppBarElevation
    ){
        BoxWithConstraints {
            val labelFontSize = calculateTabLabelFontSize(
                labels = navItems.map { stringResource(id = it.labelStringId) },
                barWidth = maxWidth
            )
            NavigationBar {
                navItems.forEach { navigationItem ->
                    val labelText = stringResource(id = navigationItem.labelStringId)
                    NavigationBarItem(
                        selected = isSelected(navigationItem.route),
                        label = {
                            Text(
                                text = labelText,
                                fontSize = labelFontSize,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        icon = {
                            Icon(
                                navigationItem.icon,
                                contentDescription = labelText
                            )
                        },
                        onClick = {
                            onUpdateSelectedTab(navigationItem.route)
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = Color.Transparent
                        )
                    )
                }
            }
        }
    }
}

/**
 * The tabs share the width of the bar, which does not grow with the font size of the device.
 * @return the font size at which the longest label still fits into its tab, at most the default size
 */
@Composable
private fun calculateTabLabelFontSize(labels: List<String>, barWidth: Dp): TextUnit {
    val textMeasurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelMedium
    val longestLabelWidth = labels.maxOf { textMeasurer.measure(it, style, maxLines = 1).size.width }
    val tabWidth = with(LocalDensity.current) { (barWidth / labels.size - TabSpacing).toPx() }
    return style.fontSize * (tabWidth / longestLabelWidth).coerceAtMost(1f)
}


data class NavigationItem(
    val labelStringId: Int,
    val icon: ImageVector = Icons.Filled.Home,
    val route: CourseTab,
) {
    companion object {
        val exercise = NavigationItem(
            labelStringId =R.string.course_ui_tab_exercises,
            icon = Icons.AutoMirrored.Filled.ListAlt,
            route = CourseTab.Exercises
        )

        val lecture = NavigationItem(
            labelStringId = R.string.course_ui_tab_lectures,
            icon = Icons.Default.School,
            route = CourseTab.Lectures
        )

        val communication = NavigationItem(
            labelStringId = R.string.course_ui_tab_communication,
            icon = Icons.AutoMirrored.Filled.Chat,
            route = CourseTab.Communication
        )

        val faq = NavigationItem(
            labelStringId = R.string.course_ui_tab_faq,
            icon = Icons.Default.QuestionMark,
            route = CourseTab.Faq
        )

        val iris = NavigationItem(
            labelStringId = R.string.course_ui_tab_iris,
            icon = Icons.Default.Visibility,
            route = CourseTab.Iris
        )

        val search = NavigationItem(
            labelStringId = de.tum.informatics.www1.artemis.native_app.feature.search.R.string.search_tab_label,
            icon = Icons.Default.Search,
            route = CourseTab.Search
        )

        val defaults = listOf(exercise, lecture, communication)
    }
}

@Composable
fun getNavigationItems(courseDataState: DataState<Course>): List<NavigationItem> {
    val items = NavigationItem.defaults.toMutableList()
    if (courseDataState.isSuccess && (courseDataState as DataState.Success).data.faqEnabled) {
        items += NavigationItem.faq
    }
    if (courseDataState.isSuccess && (courseDataState as DataState.Success).data.irisEnabled) {
        items += NavigationItem.iris
    }
    // Read from the flow, so that the tab appears when the feature toggles arrive after the course screen is shown.
    val features by FeatureAvailability.availableFeaturesFlow.collectAsState()
    if (Feature.GlobalSearch.rawValue in features) {
        items += NavigationItem.search
    }
    return items
}