package de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.EmptyDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrame
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.rememberTimeFrameSectionsState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ExerciseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.FaqDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.LectureDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.IrisDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.BoundExerciseActions
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import de.tum.informatics.www1.artemis.native_app.feature.courseview.R
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.CourseViewModel
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.SinglePageExerciseBody
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.SinglePageFaqBody
import de.tum.informatics.www1.artemis.native_app.feature.iris.IrisDestination
import de.tum.informatics.www1.artemis.native_app.feature.iris.list.IrisTab
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.SinglePageLectureBody
import de.tum.informatics.www1.artemis.native_app.feature.metis.ConversationConfiguration
import de.tum.informatics.www1.artemis.native_app.feature.metis.IgnoreCustomBackHandling
import de.tum.informatics.www1.artemis.native_app.feature.metis.NavigateToUserConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.NothingOpened
import de.tum.informatics.www1.artemis.native_app.feature.metis.OpenedConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.OpenedThread
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.UserIdentifier
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.ReportVisibleMetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.visiblemetiscontextreporter.VisibleCourse
import de.tum.informatics.www1.artemis.native_app.feature.metis.ui.SinglePageConversationBody
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultTarget
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchScope
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchConfiguration
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchTabBody
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.SearchViewModel
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf


@Serializable
private data class CourseScreenRoute(
    val courseId: Long,
    val conversationId: Long? = null,
    val postId: Long? = null,
    val username: String? = null,
    val userId: Long? = null,
    val openCommunication: Boolean = false
)

/**
 * The course screen with its communication tab opened. A separate route is needed, because a deep link
 * cannot set [CourseScreenRoute.openCommunication] to true.
 * A conversation opened through this route goes back to the conversation overview of the course.
 */
@Serializable
private data class CourseCommunicationRoute(
    val courseId: Long,
    val conversationId: Long? = null
)

/**
 * The course screen with its lecture tab opened, see [CourseCommunicationRoute] for why it needs its own route.
 */
@Serializable
private data class CourseLecturesRoute(val courseId: Long)

/**
 * The course screen with its FAQ tab opened, see [CourseCommunicationRoute] for why it needs its own route.
 */
@Serializable
private data class CourseFaqRoute(val courseId: Long)

/**
 * The course screen with its Iris tab opened.
 */
@Serializable
private data class CourseIrisRoute(
    val courseId: Long,
    val sessionId: Long? = null
)

@Serializable
sealed class CourseTab {
    @Serializable
    data object Exercises : CourseTab()

    @Serializable
    data object Lectures : CourseTab()

    @Serializable
    data object Communication : CourseTab()

    @Serializable
    data object Faq : CourseTab()

    @Serializable
    data object Iris : CourseTab()

    @Serializable
    data object Search : CourseTab()
}

fun NavController.navigateToCourse(courseId: Long, builder: NavOptionsBuilder.() -> Unit) {
    navigate(CourseScreenRoute(courseId), builder)
}

fun NavController.navigateToCourseFaq(courseId: Long) {
    navigate(CourseFaqRoute(courseId))
}

/**
 * Opens the conversation in the communication tab of the course. Back then shows the conversation overview of the
 * course.
 */
fun NavController.navigateToCourseConversation(courseId: Long, conversationId: Long) {
    navigate(CourseCommunicationRoute(courseId = courseId, conversationId = conversationId))
}

fun NavController.navigateToCourseIris(courseId: Long) {
    navigate(CourseIrisRoute(courseId))
}

fun NavGraphBuilder.course(
    onNavigateToExercise: (exerciseId: Long) -> Unit,
    onNavigateToExerciseResultView: (exerciseId: Long) -> Unit,
    onNavigateToTextExerciseParticipation: (exerciseId: Long, participationId: Long) -> Unit,
    onParticipateInQuiz: (courseId: Long, exerciseId: Long, isPractice: Boolean) -> Unit,
    onViewQuizResults: (courseId: Long, exerciseId: Long) -> Unit,
    onQuizTraining: (courseId: Long, scorePrecision: Int) -> Unit = { _, _ -> },
    onNavigateToLecture: (courseId: Long, lectureId: Long) -> Unit,
    onNavigateToFaq: (courseId: Long, faqId: Long) -> Unit,
    onNavigateToIrisChat: (courseId: Long, sessionId: Long, draft: String?) -> Unit,
    onOpenIrisDestination: (IrisDestination) -> Unit,
    onOpenAiExperience: () -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateToSearchResult: (SearchResultTarget) -> Unit,
    notificationSheet: @Composable (courseId: Long, onDismissRequest: () -> Unit) -> Unit
) {
    val deepLinks = CourseDeeplinks.ToCourse.generateLinks() +
            ExerciseDeeplinks.ToExerciseOverview.generateLinks() +
            CommunicationDeeplinks.ToConversation.generateLinks() +
            CommunicationDeeplinks.ToOneToOneChatByUsername.generateLinks() +
            CommunicationDeeplinks.ToOneToOneChatByUserId.generateLinks() +
            CommunicationDeeplinks.ToPostById.generateLinks()
    val courseScreen: @Composable (CourseScreenRoute, CourseTab, CourseIrisRoute?) -> Unit = { route, defaultTab, irisRoute ->
        val courseId = route.courseId

        val artemisContextProvider = LocalArtemisContextProvider.current
        LaunchedEffect(courseId) {
            artemisContextProvider.setCourseId(courseId)
        }

        val conversationId = route.conversationId
        val postId = route.postId
        val username = route.username
        val userId = route.userId

        // The bell shows the notifications of the course in a sheet over the course.
        var showNotifications by rememberSaveable { mutableStateOf(false) }

        CourseUiScreen(
            modifier = Modifier.fillMaxSize(),
            viewModel = koinViewModel { parametersOf(courseId) },
            courseId = courseId,
            conversationId = conversationId,
            postId = postId,
            username = username,
            userId = userId,
            openCommunication = route.openCommunication,
            defaultTab = defaultTab,
            openIris = irisRoute != null,
            irisSessionId = irisRoute?.sessionId,
            onNavigateToExercise = onNavigateToExercise,
            onNavigateToTextExerciseParticipation = onNavigateToTextExerciseParticipation,
            onNavigateToExerciseResultView = onNavigateToExerciseResultView,
            onParticipateInQuiz = { exerciseId, isPractice ->
                onParticipateInQuiz(
                    courseId,
                    exerciseId,
                    isPractice
                )
            },
            onClickViewQuizResults = onViewQuizResults,
            onQuizTraining = onQuizTraining,
            onNavigateToLecture = { lectureId -> onNavigateToLecture(courseId, lectureId) },
            onNavigateToFaq = { faqId -> onNavigateToFaq(courseId, faqId) },
            onNavigateToIrisChat = { sessionId, draft -> onNavigateToIrisChat(courseId, sessionId, draft) },
            onOpenIrisDestination = onOpenIrisDestination,
            onOpenAiExperience = onOpenAiExperience,
            onNavigateBack = onNavigateBack,
            onNavigateNotificationSection = { showNotifications = true },
            onNavigateToSearchResult = onNavigateToSearchResult
        )

        if (showNotifications) {
            notificationSheet(courseId) { showNotifications = false }
        }
    }

    animatedComposable<CourseScreenRoute>(
        deepLinks = deepLinks
    ) { backStackEntry ->
        courseScreen(backStackEntry.toRoute(), CourseTab.Exercises, null)
    }

    animatedComposable<CourseCommunicationRoute>(
        deepLinks = CommunicationDeeplinks.ToCourseCommunication.generateLinks()
    ) { backStackEntry ->
        val route: CourseCommunicationRoute = backStackEntry.toRoute()
        courseScreen(
            CourseScreenRoute(
                courseId = route.courseId,
                conversationId = route.conversationId,
                openCommunication = true
            ),
            CourseTab.Exercises,
            null
        )
    }

    animatedComposable<CourseLecturesRoute>(
        deepLinks = LectureDeeplinks.ToLectureOverview.generateLinks()
    ) { backStackEntry ->
        val route: CourseLecturesRoute = backStackEntry.toRoute()
        courseScreen(CourseScreenRoute(route.courseId), CourseTab.Lectures, null)
    }

    animatedComposable<CourseFaqRoute>(
        deepLinks = FaqDeeplinks.ToFaqOverview.generateLinks()
    ) { backStackEntry ->
        val route: CourseFaqRoute = backStackEntry.toRoute()
        courseScreen(CourseScreenRoute(route.courseId), CourseTab.Faq, null)
    }

    animatedComposable<CourseIrisRoute>(
        deepLinks = IrisDeeplinks.ToIris.generateLinks()
    ) { backStackEntry ->
        val route: CourseIrisRoute = backStackEntry.toRoute()
        courseScreen(CourseScreenRoute(courseId = route.courseId), CourseTab.Exercises, route)
    }
}

@Composable
fun CourseUiScreen(
    modifier: Modifier,
    viewModel: CourseViewModel,
    courseId: Long,
    conversationId: Long? = null,
    postId: Long? = null,
    username: String? = null,
    userId: Long? = null,
    openCommunication: Boolean = false,
    defaultTab: CourseTab = CourseTab.Exercises,
    openIris: Boolean = false,
    irisSessionId: Long? = null,
    onNavigateToExercise: (exerciseId: Long) -> Unit,
    onNavigateToTextExerciseParticipation: (exerciseId: Long, participationId: Long) -> Unit,
    onNavigateToExerciseResultView: (exerciseId: Long) -> Unit,
    onParticipateInQuiz: (exerciseId: Long, isPractice: Boolean) -> Unit,
    onClickViewQuizResults: (courseId: Long, exerciseId: Long) -> Unit,
    onQuizTraining: (courseId: Long, scorePrecision: Int) -> Unit = { _, _ -> },
    onNavigateToLecture: (lectureId: Long) -> Unit,
    onNavigateToFaq: (faqId: Long) -> Unit,
    onNavigateToIrisChat: (sessionId: Long, draft: String?) -> Unit,
    onOpenIrisDestination: (IrisDestination) -> Unit,
    onOpenAiExperience: () -> Unit,
    onNavigateBack: () -> Unit,
    onNavigateNotificationSection: (courseId: Long) -> Unit,
    onNavigateToSearchResult: (SearchResultTarget) -> Unit
) {
    ReportVisibleMetisContext(VisibleCourse(MetisContext.Course(courseId)))

    val courseDataState by viewModel.course.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    val context = LocalContext.current
    LaunchedEffect(viewModel) {
        viewModel.refreshFailed.collect {
            Toast.makeText(context, R.string.course_ui_refresh_failed, Toast.LENGTH_LONG).show()
        }
    }

    val exercisesTimeFrameDataState by viewModel.exercisesTimeFrame.collectAsState()
    val lecturesTimeFrameDataState by viewModel.lecturesTimeFrame.collectAsState()

    val collapsingContentState = remember { CollapsingContentState() }

    val exerciseQuery by viewModel.exerciseQuery.collectAsState()
    val lectureQuery by viewModel.lectureQuery.collectAsState()

    val lectureSearchConfiguration = CourseSearchConfiguration.Search(
        query = lectureQuery,
        hint = stringResource(id = R.string.course_ui_lectures_search_hint),
        onUpdateQuery = viewModel::onUpdateLectureQuery
    )

    val exerciseSearchConfiguration = CourseSearchConfiguration.Search(
        query = exerciseQuery,
        hint = stringResource(id = R.string.course_ui_exercises_search_hint),
        onUpdateQuery = viewModel::onUpdateExerciseQuery
    )



    CourseUiScreen(
        modifier = modifier,
        conversationId = conversationId,
        courseDataState = courseDataState,
        isRefreshing = isRefreshing,
        username = username,
        userId = userId,
        openCommunication = openCommunication,
        defaultTab = defaultTab,
        openIris = openIris,
        irisSessionId = irisSessionId,
        lectureSearchConfiguration = lectureSearchConfiguration,
        exerciseSearchConfiguration = exerciseSearchConfiguration,
        collapsingContentState = collapsingContentState,
        onNavigateBack = onNavigateBack,
        exercisesTimeFrameDataState = exercisesTimeFrameDataState,
        onNavigateToExercise = onNavigateToExercise,
        onNavigateToTextExerciseParticipation = onNavigateToTextExerciseParticipation,
        onParticipateInQuiz = onParticipateInQuiz,
        onNavigateToExerciseResultView = onNavigateToExerciseResultView,
        onClickViewQuizResults = onClickViewQuizResults,
        onQuizTraining = onQuizTraining,
        courseId = courseId,
        lecturesTimeFrameDataState = lecturesTimeFrameDataState,
        onNavigateToLecture = onNavigateToLecture,
        onNavigateToFaq = onNavigateToFaq,
        onNavigateToIrisChat = onNavigateToIrisChat,
        onOpenIrisDestination = onOpenIrisDestination,
        onOpenAiExperience = onOpenAiExperience,
        postId = postId,
        onReloadCourse = viewModel::onRequestReload,
        onClickStartTextExercise = { exerciseId: Long ->
            viewModel.startExercise(exerciseId) { participationId ->
                onNavigateToTextExerciseParticipation(
                    exerciseId,
                    participationId
                )
            }
        },
        onNavigateNotificationSection = { onNavigateNotificationSection(courseId) },
        onNavigateToSearchResult = onNavigateToSearchResult
    )
}

@Composable
internal fun CourseUiScreen(
    modifier: Modifier,
    courseId: Long,
    conversationId: Long? = null,
    postId: Long? = null,
    username: String? = null,
    userId: Long? = null,
    openCommunication: Boolean = false,
    defaultTab: CourseTab = CourseTab.Exercises,
    openIris: Boolean = false,
    irisSessionId: Long? = null,
    lectureSearchConfiguration: CourseSearchConfiguration,
    collapsingContentState: CollapsingContentState,
    exerciseSearchConfiguration: CourseSearchConfiguration,
    courseDataState: DataState<Course>,
    isRefreshing: Boolean = false,
    exercisesTimeFrameDataState: DataState<List<TimeFrame<Exercise>>>,
    lecturesTimeFrameDataState: DataState<List<TimeFrame<Lecture>>>,
    onNavigateToExercise: (exerciseId: Long) -> Unit,
    onNavigateToTextExerciseParticipation: (exerciseId: Long, participationId: Long) -> Unit,
    onParticipateInQuiz: (exerciseId: Long, isPractice: Boolean) -> Unit,
    onNavigateToExerciseResultView: (exerciseId: Long) -> Unit,
    onClickViewQuizResults: (courseId: Long, exerciseId: Long) -> Unit,
    onQuizTraining: (courseId: Long, scorePrecision: Int) -> Unit = { _, _ -> },
    onNavigateToLecture: (lectureId: Long) -> Unit,
    onClickStartTextExercise: (exerciseId: Long) -> Unit,
    onNavigateToFaq: (faqId: Long) -> Unit,
    onNavigateToIrisChat: (sessionId: Long, draft: String?) -> Unit,
    onOpenIrisDestination: (IrisDestination) -> Unit,
    onOpenAiExperience: () -> Unit,
    onNavigateBack: () -> Unit,
    onReloadCourse: () -> Unit,
    onNavigateNotificationSection: () -> Unit,
    onNavigateToSearchResult: (SearchResultTarget) -> Unit
) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val artemisContext by LocalArtemisContextProvider.current.collectArtemisContextAsState()

    // Get course name from courseDataState
    val courseName = remember(courseDataState) {
        when (courseDataState) {
            is DataState.Success -> courseDataState.data.title
            else -> ""
        }
    }



    val selectCourseTab = { tab: CourseTab ->
        // Reset the collapsing content state when switching tabs to show the search bar again
        collapsingContentState.resetCollapsingContent()
        navController.navigate(tab) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // This scaffold function is needed because of the way the navigation in the communication tab
    // is handled and the fact that the communicationTab supports the tablet layout. In the tablet
    // layout we want to display the scaffold always, while for the normal (phone) layout the
    // scaffold is only shown in the ConversationOverviewScreen.
    val scaffold =
        @Composable { searchConfiguration: CourseSearchConfiguration, content: @Composable () -> Unit ->
            CourseScaffold(
                modifier = modifier,
                courseDataState = courseDataState,
                serverUrl = artemisContext.serverUrl,
                courseId = courseId,
                isRefreshing = isRefreshing,
                isCourseTabSelected = { tab ->
                    val currentDestination = navBackStackEntry?.destination
                    currentDestination?.hierarchy?.any { it.hasRoute(tab::class) } == true
                },
                updateSelectedCourseTab = selectCourseTab,
                onNavigateBack = onNavigateBack,
                onReloadCourse = onReloadCourse,
                searchConfiguration = searchConfiguration,
                collapsingContentState = collapsingContentState,
                content = content,
                onNavigateNotificationSection = onNavigateNotificationSection
            )
        }

    val initialTab = when {
        conversationId != null || postId != null -> CourseTab.Communication
        username != null || userId != null -> CourseTab.Communication
        openCommunication -> CourseTab.Communication
        openIris -> CourseTab.Iris
        else -> defaultTab
    }

    NavHost(
        navController = navController,
        startDestination = initialTab::class,
    ) {
        composable<CourseTab.Exercises> {
            val sectionsState = rememberTimeFrameSectionsState()
            scaffold(exerciseSearchConfiguration) {
                Column(Modifier.fillMaxSize()) {
                    val course = (courseDataState as? DataState.Success)?.data
                    if (course != null && course.exercises.any { it is QuizExercise }) {
                        OutlinedButton(
                            onClick = { onQuizTraining(courseId, course.accuracyOfScores.toInt()) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(stringResource(R.string.course_quiz_training))
                        }
                    }
                    CourseContentUi(
                        dataState = exercisesTimeFrameDataState,
                        failureText = stringResource(R.string.course_ui_loading_exercises_failed),
                        onClickRetry = onReloadCourse
                    ) { exercises ->
                        SinglePageExerciseBody(
                            modifier = Modifier.weight(1f),
                            exercises = exercises,
                            query = if (exerciseSearchConfiguration is CourseSearchConfiguration.Search) exerciseSearchConfiguration.query else "",
                            sectionsState = sectionsState,
                            collapsingContentState = collapsingContentState,
                            onClickExercise = onNavigateToExercise,
                            actions = BoundExerciseActions(
                                onClickStartTextExercise = onClickStartTextExercise,
                                onClickOpenQuiz = { exerciseId ->
                                    onParticipateInQuiz(exerciseId, false)
                                },
                                onClickPracticeQuiz = { exerciseId ->
                                    onParticipateInQuiz(exerciseId, true)
                                },
                                onClickStartQuiz = { exerciseId ->
                                    onParticipateInQuiz(exerciseId, false)
                                },
                                onClickOpenTextExercise = onNavigateToTextExerciseParticipation,
                                onClickViewResult = onNavigateToExerciseResultView,
                                onClickViewQuizResults = { exerciseId ->
                                    onClickViewQuizResults(
                                        courseId,
                                        exerciseId
                                    )
                                }
                            ),
                            title = courseName,
                            searchConfiguration = exerciseSearchConfiguration
                        )
                    }
                }
            }
        }

        composable<CourseTab.Lectures> {
            val sectionsState = rememberTimeFrameSectionsState()
            scaffold(lectureSearchConfiguration) {
                CourseContentUi(
                    dataState = lecturesTimeFrameDataState,
                    failureText = stringResource(R.string.course_ui_loading_lectures_failed),
                    onClickRetry = onReloadCourse
                ) { lectures ->
                    SinglePageLectureBody(
                        modifier = Modifier.fillMaxSize(),
                        lectures = lectures,
                        query = if (lectureSearchConfiguration is CourseSearchConfiguration.Search)
                            lectureSearchConfiguration.query else "",
                        sectionsState = sectionsState,
                        collapsingContentState = collapsingContentState,
                        onViewExercise = onNavigateToExercise,
                        onNavigateToLectureScreen = { id -> onNavigateToLecture(id) },
                        title = courseName,
                        searchConfiguration = lectureSearchConfiguration
                    )
                }
            }
        }

        composable<CourseTab.Communication> {
            EmptyDataStateUi(
                dataState = courseDataState,
                otherwise = {
                    scaffold(CourseSearchConfiguration.DisabledSearch) {}
                }
            ) { course ->
                val isCommunicationEnabled =
                    course.courseInformationSharingConfiguration.supportsMessaging

                if (!isCommunicationEnabled) {
                    scaffold(CourseSearchConfiguration.DisabledSearch) {
                        CommunicationDisabledInfo()
                    }
                    return@EmptyDataStateUi
                }

                val initialConfiguration = remember(conversationId, postId, username, userId, openCommunication) {
                    getInitialConversationConfiguration(
                        conversationId,
                        postId,
                        username,
                        userId,
                        openCommunication
                    )
                }

                SinglePageConversationBody(
                    modifier = Modifier.fillMaxSize(),
                    courseId = courseId,
                    scaffold = scaffold,
                    collapsingContentState = collapsingContentState,
                    initialConfiguration = initialConfiguration,
                    title = courseName
                )
            }
        }

        composable<CourseTab.Faq> {
            SinglePageFaqBody(
                modifier = Modifier.fillMaxSize(),
                courseId = courseId,
                scaffold = scaffold,
                collapsingContentState = collapsingContentState,
                onNavigateToFaq = onNavigateToFaq,
                title = courseName
            )
        }

        composable<CourseTab.Iris> {
            IrisTab(
                modifier = Modifier.fillMaxSize(),
                courseId = courseId,
                scaffold = scaffold,
                collapsingContentState = collapsingContentState,
                initialSessionId = irisSessionId,
                onOpenChat = onNavigateToIrisChat,
                onOpenDestination = onOpenIrisDestination,
                onOpenAiExperience = onOpenAiExperience,
                title = courseName
            )
        }

        composable<CourseTab.Search> {
            scaffold(CourseSearchConfiguration.DisabledSearch) {
                val searchViewModel: SearchViewModel = koinViewModel {
                    parametersOf(SearchConfiguration(courseId = courseId, defaultScope = SearchScope.Course))
                }
                SearchTabBody(
                    modifier = Modifier.fillMaxSize(),
                    viewModel = searchViewModel,
                    onClickResult = { target ->
                        // Like the iOS app, a FAQ opens the FAQ tab of its course; in this course just switch tabs.
                        if (target is SearchResultTarget.Faq && target.courseId == courseId) {
                            selectCourseTab(CourseTab.Faq)
                        } else {
                            onNavigateToSearchResult(target)
                        }
                    }
                )
            }
        }
    }
}

/**
 * Shows a part of the course. The course itself is loaded, so a part that could not be loaded has its own error.
 */
@Composable
private fun <T> CourseContentUi(
    dataState: DataState<T>,
    failureText: String,
    onClickRetry: () -> Unit,
    content: @Composable (T) -> Unit
) {
    if (dataState is DataState.Failure) {
        BasicDataStateUi(
            modifier = Modifier.fillMaxSize(),
            dataState = dataState,
            failureText = failureText,
            retryButtonText = stringResource(R.string.course_ui_loading_course_try_again),
            enablePullToRefresh = false,
            onClickRetry = onClickRetry
        ) {}
    } else {
        EmptyDataStateUi(dataState = dataState, content = content)
    }
}

@Composable
private fun CommunicationDisabledInfo() {
    Box(modifier = Modifier.fillMaxSize()) {
        Text(
            modifier = Modifier
                .padding(16.dp)
                .align(Alignment.Center),
            text = stringResource(id = R.string.course_ui_communication_disabled),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

/**
 * @param openCommunication true if the conversation was opened from outside the app, e.g. by a notification, through
 * the course communication link. Back then shows the conversation overview of the course. Links within the app open
 * the conversation on top of the current screen, back returns to that screen.
 */
internal fun getInitialConversationConfiguration(
    conversationId: Long?,
    postId: Long?,
    username: String?,
    userId: Long?,
    openCommunication: Boolean
): ConversationConfiguration = when {
    conversationId != null -> {
        val chatConfig = OpenedConversation(
            _prevConfiguration = if (openCommunication) NothingOpened else IgnoreCustomBackHandling,
            conversationId = conversationId,
            openedThread = null
        )

        if (postId == null) {
            chatConfig
        } else {
            // Currently, we only end up in this case when the user clicks on a notification.
            // In this case, we want to setup the prevConfiguration to be mirror the behavior of
            // manually opening the post thread, so that the back navigation works as expected.
            OpenedConversation(
                _prevConfiguration = chatConfig.copy(_prevConfiguration = NothingOpened),
                conversationId = conversationId,
                openedThread = OpenedThread(
                    StandalonePostId.ServerSideId(postId)
                )
            )
        }
    }

    username != null -> NavigateToUserConversation(
        _prevConfiguration = IgnoreCustomBackHandling,
        userIdentifier = UserIdentifier.Username(username)
    )

    userId != null -> NavigateToUserConversation(
        _prevConfiguration = IgnoreCustomBackHandling,
        userIdentifier = UserIdentifier.UserId(userId)
    )

    else -> NothingOpened
}
