package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.TextSubmission
import de.tum.informatics.www1.artemis.native_app.core.ui.exercise.ExerciseActions
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService.ProgrammingSubmissionStateData
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.overview.ExerciseOverviewTab
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.dsl.module
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.robolectric.annotation.GraphicsMode

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseActionButtonsLayoutTest {

    @get:Rule
    val koin = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { NoLiveUpdates } })
    }

    @get:Rule
    val compose = createComposeRule()

    private val clicks = mutableListOf<String>()

    @Test
    fun `the submission and the result of a text exercise can both be opened`() = assertBothUsable(fontScale = 1f)

    @Test
    @Config(qualifiers = "w320dp-h640dp")
    fun `both buttons stay usable on a narrow screen with the largest text`() = assertBothUsable(fontScale = 2f)

    private fun assertBothUsable(fontScale: Float) {
        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale)
            ) {
                MaterialTheme {
                    ExerciseOverviewTab(
                        modifier = Modifier.fillMaxSize(),
                        exercise = assessedExercise,
                        exerciseChannel = null,
                        isLongToolbar = false,
                        webViewState = null,
                        setWebView = {},
                        webView = null,
                        actions = actions
                    )
                }
            }
        }

        val submission = bounds("View submission")
        val result = bounds("View result")

        assertFalse(submission.overlaps(result), "$submission and $result overlap")
        val screen = compose.onRoot().fetchSemanticsNode().boundsInRoot
        listOf(submission, result).forEach { button ->
            assertTrue(
                button.left >= screen.left && button.right <= screen.right && button.bottom <= screen.bottom,
                "$button is not completely on the screen $screen"
            )
        }

        compose.onNodeWithText("View submission").performClick()
        compose.onNodeWithText("View result").performClick()
        assertEquals(listOf("submission", "result"), clicks)
    }

    private fun bounds(text: String): Rect = compose
        .onNodeWithText(text)
        .assertIsDisplayed()
        .fetchSemanticsNode()
        .boundsInRoot

    private val actions = ExerciseActions(
        onClickStartTextExercise = {},
        onClickPracticeQuiz = {},
        onClickOpenQuiz = {},
        onClickStartQuiz = {},
        onClickOpenTextExercise = { clicks += "submission" },
        onClickViewResult = { clicks += "result" },
        onClickViewQuizResults = {}
    )

    private val assessedExercise = TextExercise(
        id = 1,
        studentParticipations = listOf(
            StudentParticipation.StudentParticipationImpl(
                id = 17,
                testRun = false,
                initializationState = Participation.InitializationState.FINISHED,
                submissions = listOf(
                    TextSubmission(id = 3, submitted = true, results = listOf(Result(id = 7, score = 80f, rated = true)))
                )
            )
        )
    )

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
}
