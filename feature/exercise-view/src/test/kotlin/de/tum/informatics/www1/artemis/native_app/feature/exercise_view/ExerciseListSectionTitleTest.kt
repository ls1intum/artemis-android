package de.tum.informatics.www1.artemis.native_app.feature.exercise_view

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.TimeFrame
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.timeframe.rememberTimeFrameSectionsState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService.ProgrammingSubmissionStateData
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseOverviewBody
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseListSectionTitleTest {
    @get:Rule
    val koin = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { NoLiveUpdates } })
    }

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `sections name the number of their exercises`() {
        compose.setContent {
            MaterialTheme {
                ExerciseOverviewBody(
                    modifier = Modifier.fillMaxSize(),
                    exercises = listOf(
                        TimeFrame.Current(listOf(TextExercise(id = 1, title = "Loops"))),
                        TimeFrame.NoDate(List(9) { TextExercise(id = 10L + it, title = "Exercise $it") })
                    ),
                    query = "",
                    sectionsState = rememberTimeFrameSectionsState(),
                    collapsingContentState = CollapsingContentState(),
                    onClickExercise = {},
                    selectedExerciseId = null
                )
            }
        }

        compose.onNodeWithText("Current (1 Exercise)").assertIsDisplayed()
        compose.onNodeWithText("No date associated (9 Exercises)").assertExists()
    }

    internal object NoLiveUpdates : LiveParticipationService {
        override val personalSubmissionUpdater: Flow<Result> = emptyFlow()

        override fun getLatestPendingSubmissionByParticipationIdFlow(
            participationId: Long,
            exerciseId: Long,
            personal: Boolean,
            fetchPending: Boolean
        ): Flow<ProgrammingSubmissionStateData?> = emptyFlow()

        override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
    }
}
