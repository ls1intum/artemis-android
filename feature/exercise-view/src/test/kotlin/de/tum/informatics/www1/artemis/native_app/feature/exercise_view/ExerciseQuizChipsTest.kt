package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.ExerciseOverviewChipUtil
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.TextChip
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseQuizChipsTest : BaseComposeTest() {

    @Test
    fun `a quiz shows its duration and mode`() {
        val quiz = QuizExercise(duration = 630, quizMode = QuizExercise.QuizMode.SYNCHRONIZED)

        val chips = textChips(quiz)

        assertEquals("10 min, 30 sec", chips["Duration"])
        assertEquals("All at once", chips["Quiz mode"])
    }

    @Test
    fun `a duration without seconds only names the minutes`() {
        assertEquals("10 min", textChips(QuizExercise(duration = 600))["Duration"])
    }

    @Test
    fun `other exercises have neither a duration nor a mode`() {
        val chips = textChips(TextExercise())

        assertEquals(emptySet(), chips.keys.intersect(setOf("Duration", "Quiz mode")))
    }

    private fun textChips(exercise: Exercise): Map<String, String> {
        var chips = emptyMap<String, String>()
        composeTestRule.setContent {
            chips = ExerciseOverviewChipUtil.buildMainChips(exercise)
                .filterIsInstance<TextChip>()
                .associate { it.title to it.value }
        }
        composeTestRule.waitForIdle()
        return chips
    }
}
