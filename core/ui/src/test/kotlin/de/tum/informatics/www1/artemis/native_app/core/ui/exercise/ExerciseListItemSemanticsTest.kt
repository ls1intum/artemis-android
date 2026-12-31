package de.tum.informatics.www1.artemis.native_app.core.ui.exercise

import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService.ProgrammingSubmissionStateData
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseListItemSemanticsTest {

    @get:Rule
    val koin = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { NoLiveUpdates } })
    }

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the card is read as one with its difficulty`() {
        show(CATEGORIES)

        compose.onNode(
            hasText("Sorting") and
                    hasText("No due date") and
                    hasText(CATEGORIES.first()) and
                    hasContentDescription("Difficulty: Hard")
        ).assertExists()
    }

    @Test
    fun `nothing in the card scrolls`() {
        show(CATEGORIES)

        // A screen reader stops at every child of a scrollable element
        compose.onAllNodes(hasScrollAction(), useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun `all categories are visible on a narrow card`() {
        show(CATEGORIES)

        CATEGORIES.forEach { compose.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }
    }

    private fun show(categories: List<String>) {
        compose.setContent {
            MaterialTheme {
                ExerciseListItem(
                    modifier = Modifier.width(240.dp),
                    exercise = TextExercise(
                        id = 1,
                        title = "Sorting",
                        difficulty = Exercise.Difficulty.HARD,
                        categories = categories.map { Exercise.Category(category = it, colorValue = null) }
                    ),
                    onClickExercise = {}
                )
            }
        }
    }

    private object NoLiveUpdates : LiveParticipationService {
        override val personalSubmissionUpdater: Flow<Result> = emptyFlow()

        override fun getLatestPendingSubmissionByParticipationIdFlow(
            participationId: Long,
            exerciseId: Long,
            personal: Boolean,
            fetchPending: Boolean
        ): Flow<ProgrammingSubmissionStateData?> = emptyFlow()

        override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
    }

    private companion object {
        val CATEGORIES = listOf("Algorithms", "Data structures", "Homework", "Recursion")
    }
}
