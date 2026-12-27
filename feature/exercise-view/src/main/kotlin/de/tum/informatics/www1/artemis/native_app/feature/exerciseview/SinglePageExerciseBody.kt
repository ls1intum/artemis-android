package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.ui.ArtemisAppLayout
import de.tum.informatics.www1.artemis.native_app.core.ui.R as CoreUiR
import de.tum.informatics.www1.artemis.native_app.core.ui.R.drawable.sidebar_icon
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrame
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrameSectionsState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.tablet.LayoutAwareTwoColumnLayout
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.BoundExerciseActions
import de.tum.informatics.www1.artemis.native_app.core.ui.getArtemisAppLayout
import de.tum.informatics.www1.artemis.native_app.core.ui.isTabletPortrait

@Composable
fun SinglePageExerciseBody(
    modifier: Modifier,
    exercises: List<TimeFrame<Exercise>>,
    query: String,
    sectionsState: TimeFrameSectionsState,
    collapsingContentState: CollapsingContentState,
    onClickExercise: (Long) -> Unit,
    actions: BoundExerciseActions,
    title: String,
    searchConfiguration: CourseSearchConfiguration
) {
    val layout = getArtemisAppLayout()
    val isTabletPortrait = layout.isTabletPortrait

    var config: ExerciseConfiguration by rememberSaveable { mutableStateOf(NothingOpened) }
    var isSidebarOpen by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(isTabletPortrait) {
        if (isTabletPortrait && config is OpenedExercise) isSidebarOpen = false
    }
    val onSidebarToggle: () -> Unit = { isSidebarOpen = !isSidebarOpen }

    val openExercise: (Long) -> Unit = { id ->
        if (isTabletPortrait) isSidebarOpen = false
        config = OpenedExercise(config, id)
    }

    val resetToSidebar = {
        isSidebarOpen = true
        config = NothingOpened
    }

    val detailPane = rememberExerciseDetailPane((config as? OpenedExercise)?.exerciseId) { contentMod ->
        when (val conf = config) {
            NothingOpened -> {
                IconButton(onClick = onSidebarToggle) {
                    Icon(
                        painter = painterResource(id = sidebar_icon),
                        contentDescription = stringResource(CoreUiR.string.sidebar_button_description)
                    )
                }
                Box(
                    modifier = contentMod.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(stringResource(id = R.string.exercise_list_exercise_item_not_selected))
                }
            }

            is OpenedExercise -> {
                ExerciseDetailContent(
                    exerciseId = conf.exerciseId,
                    viewMode = ExerciseViewMode.Overview,
                    onNavigateBack = {
                        resetToSidebar()
                    },
                    actions = actions,
                    onSidebarToggle = onSidebarToggle,
                )
            }
        }
    }

    // In portrait mode, first back press resets to exercise list. In landscape mode, the list is always visible.
    BackHandler(enabled = isTabletPortrait && config is OpenedExercise) {
        resetToSidebar()
    }

    when (layout) {
        ArtemisAppLayout.Phone -> {
            ExerciseOverviewBody(
                modifier = modifier,
                exercises = exercises,
                query = query,
                sectionsState = sectionsState,
                collapsingContentState = collapsingContentState,
                onClickExercise = onClickExercise,
                selectedExerciseId = null // No selection in phone mode
            )
        }

        ArtemisAppLayout.Tablet -> {
            LayoutAwareTwoColumnLayout(
                modifier = modifier,
                isSidebarOpen = isSidebarOpen,
                onSidebarToggle = onSidebarToggle,
                optionalColumn = { sideMod ->
                    ExerciseOverviewBody(
                        modifier = sideMod,
                        exercises = exercises,
                        query = query,
                        sectionsState = sectionsState,
                        collapsingContentState = collapsingContentState,
                        onClickExercise = openExercise,
                        selectedExerciseId = (config as? OpenedExercise)?.exerciseId
                    )
                },
                priorityColumn = detailPane,
                title = title,
                searchConfiguration = searchConfiguration
            )
        }
    }
}

@Composable
fun ExerciseOverviewBody(
    modifier: Modifier,
    exercises: List<TimeFrame<Exercise>>,
    query: String,
    sectionsState: TimeFrameSectionsState,
    collapsingContentState: CollapsingContentState,
    onClickExercise: (Long) -> Unit,
    selectedExerciseId: Long?
) {
    ExerciseListUi(
        modifier = modifier,
        exercises = exercises,
        query = query,
        sectionsState = sectionsState,
        collapsingContentState = collapsingContentState,
        onClickExercise = onClickExercise,
        selectedExerciseId = selectedExerciseId
    )
}
