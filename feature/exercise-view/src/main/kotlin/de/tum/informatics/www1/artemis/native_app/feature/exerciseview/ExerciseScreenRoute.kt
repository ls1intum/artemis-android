package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.ui.common.BasicDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.common.EmptyDataStateUi
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ExerciseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.BoundExerciseActions
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.KSerializableNavType
import de.tum.informatics.www1.artemis.native_app.core.ui.navigation.animatedComposable
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.ExerciseScreen
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.participate.textexercise.TextExerciseParticipationScreen
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.viewresult.ViewResultScreen
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import kotlin.reflect.typeOf

object ExerciseViewDestination {
    /**
     * Set this to true to on the backStackEntry and the exercise will be reloaded
     */
    const val REQUIRE_RELOAD_KEY = "requireReload"
}

@Serializable
sealed interface ExerciseViewUiNestedNavigation {

    /**
     * Display the exercise view
     */
    @Serializable
    data object Home : ExerciseViewUiNestedNavigation

    /**
     * View the latest result
     */
    @Serializable
    data object Result : ExerciseViewUiNestedNavigation

    @Serializable
    data class ParticipateTextExercise(val participationId: Long) : ExerciseViewUiNestedNavigation
}

@Serializable
data class ExerciseScreenRoute(
    val exerciseId: Long,
    val viewMode: ExerciseViewMode = ExerciseViewMode.Overview,
    val showSideBarIcon: Boolean = false
)

fun NavController.navigateToExercise(
    exerciseId: Long,
    showSideBarIcon: Boolean = false,
    viewMode: ExerciseViewMode,
    builder: NavOptionsBuilder.() -> Unit
) {
    navigate(ExerciseScreenRoute(exerciseId, viewMode, showSideBarIcon), builder)
}

fun NavGraphBuilder.exercise(
    onNavigateBack: () -> Unit,
    onParticipateInQuiz: (courseId: Long, exerciseId: Long, isPractice: Boolean) -> Unit,
    onClickViewQuizResults: (courseId: Long, exerciseId: Long) -> Unit
) {
    animatedComposable<ExerciseScreenRoute>(
        typeMap = mapOf(typeOf<ExerciseViewMode>() to ExerciseViewModeNavType),
        deepLinks = ExerciseDeeplinks.ToExercise.generateLinks() +
                ExerciseDeeplinks.ToExerciseOfType.generateLinks() +
                ExerciseDeeplinks.ToExerciseCourseAgnostic.generateLinks(),
    ) { backStackEntry ->
        val route: ExerciseScreenRoute = backStackEntry.toRoute()

        val exerciseId = route.exerciseId
        val viewMode: ExerciseViewMode = route.viewMode

        val exerciseViewModel = koinViewModel<ExerciseViewModel> { parametersOf(exerciseId) }

        val nestedNavController = rememberNavController()

        SideEffect {
            val isReloadRequested =
                backStackEntry.savedStateHandle.remove<Boolean>(ExerciseViewDestination.REQUIRE_RELOAD_KEY)

            if (isReloadRequested == true) {
                exerciseViewModel.onRequestReload()
            }
        }

        val startDestination: ExerciseViewUiNestedNavigation = when (viewMode) {
            ExerciseViewMode.Overview -> ExerciseViewUiNestedNavigation.Home
            is ExerciseViewMode.TextParticipation -> ExerciseViewUiNestedNavigation.ParticipateTextExercise(
                participationId = viewMode.participationId
            )

            ExerciseViewMode.ViewResult -> ExerciseViewUiNestedNavigation.Result
        }

        val nestedNavigateUp: () -> Unit = {
            if (nestedNavController.previousBackStackEntry != null) {
                nestedNavController.navigateUp()
            } else {
                onNavigateBack()
            }
        }

        NavHost(navController = nestedNavController, startDestination = startDestination) {
            animatedComposable<ExerciseViewUiNestedNavigation.Home> { homeEntry ->
                ReloadExerciseOnReturn(homeEntry, exerciseViewModel::onRequestReload)

                ExerciseScreen(
                    modifier = Modifier.fillMaxSize(),
                    viewModel = exerciseViewModel,
                    onViewResult = {
                        nestedNavController.navigate(ExerciseViewUiNestedNavigation.Result)
                    },
                    onViewTextExerciseParticipationScreen = { participationId ->
                        nestedNavController.navigate(
                            ExerciseViewUiNestedNavigation.ParticipateTextExercise(
                                participationId
                            )
                        )
                    },
                    onParticipateInQuiz = { courseId, isPractice ->
                        onParticipateInQuiz(courseId, exerciseId, isPractice)
                    },
                    onClickViewQuizResults = { courseId ->
                        onClickViewQuizResults(courseId, exerciseId)
                    },
                    showSideBarIcon = route.showSideBarIcon,
                )
            }

            animatedComposable<ExerciseViewUiNestedNavigation.Result> {
                ViewResultScreen(
                    modifier = Modifier.fillMaxSize(),
                    viewModel = exerciseViewModel,
                    onCloseResult = nestedNavigateUp
                )
            }

            animatedComposable<ExerciseViewUiNestedNavigation.ParticipateTextExercise> { backStackEntry ->
                val nestedRoute: ExerciseViewUiNestedNavigation.ParticipateTextExercise =
                    backStackEntry.toRoute()

                val participationId: Long = nestedRoute.participationId

                RequestExerciseReloadOnReturn(nestedNavController)

                val exerciseDataState by exerciseViewModel.exerciseDataState.collectAsState()

                EmptyDataStateUi(dataState = exerciseDataState) { exercise ->
                    TextExerciseParticipationScreen(
                        modifier = Modifier.fillMaxSize(),
                        viewModel = koinViewModel { parametersOf(exercise.id, participationId) },
                        exercise = exercise,
                        onNavigateUp = nestedNavigateUp
                    )
                }
            }
        }
    }
}

/**
 * The student can submit in the current destination, so the previous one has to reload the exercise when it is shown again.
 */
@Composable
internal fun RequestExerciseReloadOnReturn(navController: NavController) {
    LaunchedEffect(navController) {
        navController.previousBackStackEntry?.savedStateHandle?.set(ExerciseViewDestination.REQUIRE_RELOAD_KEY, true)
    }
}

/**
 * Waits until the destination is resumed, because it is still composed while the next one opens.
 */
@Composable
internal fun ReloadExerciseOnReturn(backStackEntry: NavBackStackEntry, onReload: () -> Unit) {
    LifecycleResumeEffect(Unit, lifecycleOwner = backStackEntry) {
        if (backStackEntry.savedStateHandle.remove<Boolean>(ExerciseViewDestination.REQUIRE_RELOAD_KEY) == true) {
            onReload()
        }

        onPauseOrDispose {}
    }
}

@Composable
internal fun <T> ExerciseDataStateUi(
    modifier: Modifier,
    value: DataState<T>,
    isRefreshing: Boolean,
    onSuccess: @Composable (BoxScope.(T) -> Unit),
    onClickRetry: () -> Unit
) {
    BasicDataStateUi(
        modifier = modifier,
        dataState = value,
        loadingText = stringResource(id = R.string.exercise_view_loading),
        failureText = stringResource(id = R.string.exercise_view_failure),
        retryButtonText = stringResource(id = R.string.exercise_view_try_again),
        isRefreshing = isRefreshing,
        onClickRetry = onClickRetry,
        successUi = onSuccess
    )
}

internal val ExerciseViewModeNavType: KSerializableNavType<ExerciseViewMode> = KSerializableNavType(
    isNullableAllowed = false,
    serializer = ExerciseViewMode.serializer()
)

@Serializable
sealed interface ExerciseViewMode {
    @Serializable
    @SerialName("overview")
    data object Overview : ExerciseViewMode

    @Serializable
    @SerialName("text_participation")
    data class TextParticipation(val participationId: Long) : ExerciseViewMode

    @Serializable
    @SerialName("view_result")
    data object ViewResult : ExerciseViewMode
}

internal val DataState<Exercise>.courseId: Long?
    @Composable get() = remember(this) {
        derivedStateOf {
            bind { it.course?.id }.orNull()
        }
    }.value

@Composable
fun ExerciseDetailContent(
    exerciseId: Long,
    viewMode: ExerciseViewMode = ExerciseViewMode.Overview,
    onNavigateBack: () -> Unit,
    actions: BoundExerciseActions,
    onSidebarToggle: () -> Unit = {}
) {
    val vm: ExerciseViewModel = koinViewModel(key = "exercise|$exerciseId") {
        parametersOf(exerciseId)
    }

    val nestedNav = rememberNavController()

    val startDestination = when (viewMode) {
        ExerciseViewMode.Overview              -> ExerciseViewUiNestedNavigation.Home
        is ExerciseViewMode.TextParticipation  ->
            ExerciseViewUiNestedNavigation.ParticipateTextExercise(viewMode.participationId)
        ExerciseViewMode.ViewResult            -> ExerciseViewUiNestedNavigation.Result
    }

    NavHost(
        navController    = nestedNav,
        startDestination = startDestination
    ) {
        animatedComposable<ExerciseViewUiNestedNavigation.Home> { homeEntry ->
            ReloadExerciseOnReturn(homeEntry, vm::onRequestReload)

            ExerciseScreen(
                modifier = Modifier.fillMaxSize(),
                viewModel = vm,
                onViewResult = { nestedNav.navigate(ExerciseViewUiNestedNavigation.Result) },
                onViewTextExerciseParticipationScreen = { pid ->
                    nestedNav.navigate(
                        ExerciseViewUiNestedNavigation.ParticipateTextExercise(pid)
                    )
                },
                onParticipateInQuiz = { _, isPractice ->
                    if (isPractice) {
                        actions.onClickPracticeQuiz(exerciseId)
                    } else {
                        actions.onClickStartQuiz(exerciseId)
                    }
                },
                onClickViewQuizResults = { courseId ->
                    actions.onClickViewQuizResults(exerciseId)
                },
                onSidebarToggle = onSidebarToggle
            )
        }

        animatedComposable<ExerciseViewUiNestedNavigation.Result> {
            ViewResultScreen(
                modifier = Modifier.fillMaxSize(),
                viewModel = vm,
                onCloseResult = {
                    if (!nestedNav.navigateUp()) onNavigateBack()
                }
            )
        }

        animatedComposable<ExerciseViewUiNestedNavigation.ParticipateTextExercise> { entry ->
            val route: ExerciseViewUiNestedNavigation.ParticipateTextExercise = entry.toRoute()
            val participationId = route.participationId

            RequestExerciseReloadOnReturn(nestedNav)

            val exerciseState by vm.exerciseDataState.collectAsState()

            EmptyDataStateUi(dataState = exerciseState) { exercise ->
                TextExerciseParticipationScreen(
                    modifier = Modifier.fillMaxSize(),
                    viewModel = koinViewModel {
                        parametersOf(exerciseId, participationId)
                    },
                    exercise = exercise,
                    onNavigateUp = {
                        if (!nestedNav.navigateUp()) onNavigateBack()
                    }
                )
            }
        }
    }
}
