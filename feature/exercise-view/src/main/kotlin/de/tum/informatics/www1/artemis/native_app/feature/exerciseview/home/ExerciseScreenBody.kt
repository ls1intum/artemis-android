package de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.ExerciseActions
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseDataStateUi
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.ExerciseOverviewTab
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat


@Composable
internal fun ExerciseScreenBody(
    modifier: Modifier,
    exerciseDataState: DataState<Exercise>,
    isRefreshing: Boolean,
    exerciseChannelDataState: DataState<ChannelChat>,
    isLongToolbar: Boolean,
    actions: ExerciseActions,
    onClickRetry: () -> Unit
) {
    ExerciseDataStateUi(
        modifier = modifier,
        onClickRetry = onClickRetry,
        value = exerciseDataState,
        isRefreshing = isRefreshing,
        onSuccess = { exercise ->
            Column(
                modifier = Modifier.fillMaxSize()
            ) {
                val exerciseChannel = exerciseChannelDataState.bind { it }.orNull()

                ExerciseOverviewTab(
                    modifier = Modifier.fillMaxSize(),
                    exercise = exercise,
                    exerciseChannel = exerciseChannel,
                    isLongToolbar = isLongToolbar,
                    actions = actions,
                )

            }
        }
    )
}