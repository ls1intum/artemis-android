package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.junit4.createComposeRule
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.ExerciseOverviewChipUtil
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.OverviewChipData
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseDueDateChipTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `submission stays open until the individual due date`() {
        val now = Clock.System.now()
        val exercise = TextExercise(
            dueDate = now - 1.days,
            studentParticipations = listOf(
                StudentParticipation.StudentParticipationImpl(testRun = false, individualDueDate = now + 4.days)
            )
        )
        var titles = emptyList<String>()
        var dueTitle = ""

        compose.setContent {
            dueTitle = stringResource(R.string.exercise_chips_submission_due_title)
            titles = ExerciseOverviewChipUtil.buildMainChips(exercise).map(OverviewChipData::title)
        }

        compose.runOnIdle { assertTrue(dueTitle in titles) }
    }
}
