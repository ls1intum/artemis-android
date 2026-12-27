package de.tum.informatics.www1.artemis.native_app.feature.exercise_view

import androidx.compose.ui.test.junit4.createComposeRule
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise.IncludedInOverallScore
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.ExerciseColors
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.ExerciseOverviewChipUtil
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.SpecialBadgeData
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class IncludedInScoreChipTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `an exercise that does not count is optional`() {
        assertEquals(
            listOf(SpecialBadgeData("Optional", ExerciseColors.Type.notIncluded)),
            badgesOf(IncludedInOverallScore.NOT_INCLUDED)
        )
    }

    @Test
    fun `a bonus exercise has the colour of the exercise list`() {
        assertEquals(
            listOf(SpecialBadgeData("Bonus", ExerciseColors.Type.bonus)),
            badgesOf(IncludedInOverallScore.INCLUDED_AS_BONUS)
        )
    }

    @Test
    fun `an exercise that counts completely has no badge`() {
        assertEquals(emptyList(), badgesOf(IncludedInOverallScore.INCLUDED_COMPLETELY))
    }

    private fun badgesOf(included: IncludedInOverallScore): List<SpecialBadgeData> {
        var badges: List<SpecialBadgeData>? = null
        compose.setContent {
            badges = ExerciseOverviewChipUtil
                .buildCategoryChip(TextExercise(id = 1, includedInOverallScore = included))
                ?.badges
        }
        compose.waitForIdle()
        return badges.orEmpty()
    }
}
