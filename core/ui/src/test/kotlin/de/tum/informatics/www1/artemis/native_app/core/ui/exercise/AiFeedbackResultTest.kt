package de.tum.informatics.www1.artemis.native_app.core.ui.exercise

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import org.robolectric.annotation.GraphicsMode

/** The expected icons and colours are those of getResultIconClass and getTextColorClass in the web client. */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AiFeedbackResultTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = Clock.System.now()
    private var primary = Color.Unspecified
    private var muted = Color.Unspecified
    private var expectedIcon by mutableStateOf<ExpectedIcon?>(null)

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
        assertIcon(Icons.AutoMirrored.Filled.Help, muted)
        assertProgressIndicators(0)
    }

    @Test
    fun `failed feedback is an error without a score`() {
        show(aiResult.copy(successful = false, completionDate = now - 1.days))

        assertEquals(
            ExerciseColors.Result.bad,
            colorOf(context.getString(R.string.exercise_result_ai_feedback_failed))
        )
        assertIcon(Icons.Default.Cancel, ExerciseColors.Result.bad)
    }

    @Test
    fun `successful feedback shows a muted preliminary score`() {
        show(aiResult.copy(successful = true, score = 30f))

        assertEquals(muted, colorOf("30% preliminary"))
        assertIcon(Icons.Default.CheckCircle, muted)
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
        assertIcon(Icons.Default.Cancel, ExerciseColors.Result.bad)
    }

    private fun show(result: Result, exercise: Exercise = TextExercise(maxPoints = 10f)) {
        compose.setContent {
            MaterialTheme {
                primary = MaterialTheme.colorScheme.primary
                muted = MaterialTheme.colorScheme.secondary
                Column {
                    ExerciseResult(
                        modifier = Modifier.testTag(RESULT_TAG),
                        templateStatus = ResultTemplateStatus.HasResult(result),
                        exercise = exercise
                    )
                    expectedIcon?.let {
                        Icon(it.imageVector, null, Modifier.testTag(EXPECTED_ICON_TAG), it.tint)
                    }
                }
            }
        }
    }

    /** Compares the pixels, since the icon next to the text has no semantics. */
    private fun assertIcon(imageVector: ImageVector, tint: Color) {
        expectedIcon = ExpectedIcon(imageVector, tint)

        val expected = compose.onNodeWithTag(EXPECTED_ICON_TAG).captureToImage().toPixelMap()
        val result = compose.onNodeWithTag(RESULT_TAG).captureToImage().toPixelMap()
        assertEquals(drawnPixels(expected, expected.width), drawnPixels(result, expected.width))
    }

    /** The rows of the first [width] columns that are not empty. */
    private fun drawnPixels(pixels: PixelMap, width: Int): List<List<Int>> = (0 until pixels.height)
        .map { y -> (0 until width).map { x -> pixels[x, y].toArgb() } }
        .filter { row -> row.distinct().size > 1 }
        .also { assertTrue(it.isNotEmpty()) }

    private fun colorOf(text: String): Color {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().layoutInput.style.color
    }

    private fun assertProgressIndicators(count: Int) {
        compose.onAllNodes(hasProgressBarRangeInfo(ProgressBarRangeInfo.Indeterminate)).assertCountEquals(count)
    }

    private class ExpectedIcon(val imageVector: ImageVector, val tint: Color)

    private companion object {
        const val RESULT_TAG = "result"
        const val EXPECTED_ICON_TAG = "expected icon"
    }
}
