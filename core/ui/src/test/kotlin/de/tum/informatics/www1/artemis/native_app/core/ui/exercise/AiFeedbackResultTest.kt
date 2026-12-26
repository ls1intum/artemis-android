package de.tum.informatics.www1.artemis.native_app.core.ui.exercise

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.ExerciseColors
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/** The expected icons and colours are those of getResultIconClass and getTextColorClass in the web client. */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AiFeedbackResultTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = Clock.System.now()
    private var primary = Color.Unspecified
    private var muted = Color.Unspecified
    private var state: AiFeedbackState? = null

    private val aiResult = Result(
        id = 1,
        score = 0f,
        rated = true,
        assessmentType = Exercise.AssessmentType.AUTOMATIC_ATHENA
    )

    @Test
    fun `requested feedback is in progress and not a failed result`() {
        show(aiResult.copy(completionDate = now + 5.minutes))

        assertEquals(primary, colorOf(context.getString(R.string.exercise_result_ai_feedback_in_progress)))
        assertProgressIndicators(1)
    }

    @Test
    fun `feedback that did not arrive in time has timed out`() {
        show(aiResult.copy(completionDate = now - 1.days))

        assertEquals(muted, colorOf(context.getString(R.string.exercise_result_ai_feedback_timed_out)))
        assertEquals(Icons.AutoMirrored.Filled.Help, state?.icon)
        assertProgressIndicators(0)
    }

    @Test
    fun `failed feedback is an error without a score`() {
        show(aiResult.copy(successful = false, completionDate = now - 1.days))

        assertEquals(
            ExerciseColors.Result.bad,
            colorOf(context.getString(R.string.exercise_result_ai_feedback_failed))
        )
        assertEquals(Icons.Default.Cancel, state?.icon)
    }

    @Test
    fun `successful feedback shows a muted preliminary score`() {
        show(aiResult.copy(successful = true, score = 30f))

        assertEquals(muted, colorOf("30% preliminary"))
        assertEquals(Icons.Default.CheckCircle, state?.icon)
    }

    @Test
    fun `successful feedback of a programming exercise does not mention a build`() {
        show(aiResult.copy(successful = true, score = 90f), ProgrammingExercise(maxPoints = 10f))

        assertEquals(muted, colorOf("90% preliminary"))
    }

    @Test
    fun `other results keep the colour of their score`() {
        show(aiResult.copy(assessmentType = Exercise.AssessmentType.MANUAL, successful = false, score = 30f))

        assertEquals(ExerciseColors.Result.bad, colorOf("30%"))
        assertEquals(null, state)
    }

    private fun show(result: Result, exercise: Exercise = TextExercise(maxPoints = 10f)) {
        compose.setContent {
            MaterialTheme {
                primary = MaterialTheme.colorScheme.primary
                muted = MaterialTheme.colorScheme.secondary
                state = result.aiFeedbackState()
                ExerciseResult(
                    modifier = Modifier,
                    templateStatus = ResultTemplateStatus.HasResult(result),
                    exercise = exercise
                )
            }
        }
    }

    private fun colorOf(text: String): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.color
    }

    private fun assertProgressIndicators(count: Int) {
        compose.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertCountEquals(count)
    }
}
