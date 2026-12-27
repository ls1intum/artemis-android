package de.tum.informatics.www1.artemis.native_app.core.ui.exercise

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation.InitializationState
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.ProgrammingSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Submission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.TextSubmission
import de.tum.informatics.www1.artemis.native_app.core.ui.R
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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The server saves requested and failed AI feedback without a score. It is not rated in text and modeling exercises, but
 * it is in programming exercises.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AiFeedbackStatusTest {
    @get:Rule
    val koin = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { NoLiveUpdates } })
    }

    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val now = Clock.System.now()

    private val requested = Result(
        id = 2,
        rated = false,
        assessmentType = Exercise.AssessmentType.AUTOMATIC_ATHENA,
        completionDate = now + 5.minutes
    )
    private val failed = requested.copy(successful = false, completionDate = now)
    private val successful = requested.copy(successful = true, rated = true, score = 30f, completionDate = now)

    @Test
    fun `requested feedback of a text exercise is in progress`() {
        showText(requested)

        assertShown(R.string.exercise_result_ai_feedback_in_progress)
        assertNoResultToView()
    }

    @Test
    fun `failed feedback of a text exercise is named`() {
        showText(failed)

        assertShown(R.string.exercise_result_ai_feedback_failed)
        assertNoResultToView()
    }

    @Test
    fun `feedback of a text exercise that did not arrive has timed out`() {
        showText(requested.copy(completionDate = now - 1.minutes))

        assertShown(R.string.exercise_result_ai_feedback_timed_out)
    }

    @Test
    fun `feedback does not wait for the assessment of the tutors`() {
        showText(requested, assessmentDueDate = now + 3.days)

        assertShown(R.string.exercise_result_ai_feedback_in_progress)
    }

    @Test
    fun `feedback for a late submission is in progress as well`() {
        showText(requested, dueDate = now - 3.days)

        assertShown(R.string.exercise_result_ai_feedback_in_progress)
    }

    @Test
    fun `newly requested feedback does not replace the score of older feedback`() {
        showText(successful, requested.copy(id = 3))

        assertScoreOfFeedbackShown()
    }

    @Test
    fun `newly failed feedback does not replace the score of older feedback`() {
        showText(successful, failed.copy(id = 3))

        assertScoreOfFeedbackShown()
    }

    @Test
    fun `the newest unrated feedback is shown without a rated result`() {
        showText(failed, requested.copy(id = 3))

        assertShown(R.string.exercise_result_ai_feedback_in_progress)
    }

    @Test
    fun `unrated feedback does not replace the assessment of a tutor`() {
        val assessment = Result(
            id = 1,
            rated = true,
            score = 80f,
            assessmentType = Exercise.AssessmentType.MANUAL
        )
        showText(assessment, requested)

        compose.onNodeWithText("80%", substring = true).assertExists()
        assertHidden(R.string.exercise_result_ai_feedback_in_progress)
    }

    @Test
    fun `existing feedback shows its score and can be viewed`() {
        showText(successful)

        assertScoreOfFeedbackShown()
    }

    @Test
    fun `requested feedback of a programming exercise is in progress`() {
        showProgramming(requested.copy(rated = true))

        assertShown(R.string.exercise_result_ai_feedback_in_progress)
        assertNoResultToView()
    }

    @Test
    fun `failed feedback of a programming exercise is named`() {
        showProgramming(failed.copy(rated = true))

        assertShown(R.string.exercise_result_ai_feedback_failed)
    }

    private fun showText(vararg results: Result, dueDate: Instant? = null, assessmentDueDate: Instant? = null) = show(
        TextExercise(
            maxPoints = 10f,
            dueDate = dueDate,
            assessmentDueDate = assessmentDueDate,
            studentParticipations = participationWith(
                TextSubmission(submitted = true, submissionDate = now - 1.days, results = results.toList())
            )
        )
    )

    private fun showProgramming(result: Result) = show(
        ProgrammingExercise(
            maxPoints = 10f,
            studentParticipations = participationWith(ProgrammingSubmission(results = listOf(result)))
        )
    )

    private fun participationWith(submission: Submission) = listOf(
        StudentParticipation.StudentParticipationImpl(
            id = 1,
            testRun = false,
            initializationState = InitializationState.FINISHED,
            submissions = listOf(submission)
        )
    )

    private fun show(exercise: Exercise) {
        compose.setContent {
            MaterialTheme {
                ProvideDefaultExerciseTemplateStatus(exercise) {
                    Column {
                        ParticipationStatusUi(modifier = Modifier, exercise = exercise)
                        ExerciseActionButtons(
                            modifier = Modifier,
                            exercise = exercise,
                            actions = ExerciseActions({}, {}, {}, {}, {}, {}, {})
                        )
                    }
                }
            }
        }
    }

    private fun assertScoreOfFeedbackShown() {
        compose.onNodeWithText("30% preliminary", substring = true).assertExists()
        compose.onNodeWithText(context.getString(R.string.exercise_actions_view_result_button)).assertExists()
    }

    private fun assertShown(@StringRes text: Int) {
        compose.onNodeWithText(context.getString(text)).assertExists()
    }

    private fun assertHidden(@StringRes text: Int) {
        compose.onNodeWithText(context.getString(text)).assertDoesNotExist()
    }

    private fun assertNoResultToView() = assertHidden(R.string.exercise_actions_view_result_button)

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
