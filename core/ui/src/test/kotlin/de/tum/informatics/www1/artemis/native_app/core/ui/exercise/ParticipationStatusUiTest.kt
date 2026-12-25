package de.tum.informatics.www1.artemis.native_app.core.ui.exercise

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.ProgrammingExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.Participation.InitializationState
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.ProgrammingSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.QuizSubmission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Submission
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.TextSubmission
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ParticipationStatusUiTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val past = Clock.System.now() - 1.days
    private val future = Clock.System.now() + 3.days

    private val liveParticipationService = object : LiveParticipationService {
        override val personalSubmissionUpdater: Flow<Result> = emptyFlow()

        override fun getLatestPendingSubmissionByParticipationIdFlow(
            participationId: Long,
            exerciseId: Long,
            personal: Boolean,
            fetchPending: Boolean
        ): Flow<LiveParticipationService.ProgrammingSubmissionStateData?> = emptyFlow()

        override fun subscribeForParticipationChanges(): Flow<StudentParticipation> = emptyFlow()
    }

    @Test
    fun `started text exercise has no status before the due date`() {
        show(TextExercise(dueDate = future, studentParticipations = started()))

        assertStatus(R.string.exercise_status_dash)
    }

    @Test
    fun `started text exercise with an empty submission has no status before the due date`() {
        show(TextExercise(dueDate = future, studentParticipations = started(TextSubmission(submitted = false))))

        assertStatus(R.string.exercise_status_dash)
    }

    @Test
    fun `started text exercise is not submitted after the due date`() {
        show(TextExercise(dueDate = past, studentParticipations = started(TextSubmission(submitted = false))))

        assertStatus(R.string.exercise_exercise_not_submitted)
    }

    @Test
    fun `text exercise is submitted even if the overview omits the submission`() {
        show(TextExercise(dueDate = past, studentParticipations = finished()))

        assertStatus(R.string.exercise_user_submitted)
    }

    @Test
    fun `text exercise with a submission waits for grading after the due date`() {
        val submission = TextSubmission(submitted = true, submissionDate = past - 1.days)
        show(TextExercise(dueDate = past, studentParticipations = finished(submission)))

        assertStatus(R.string.exercise_result_submitted_waiting_for_grading)
    }

    @Test
    fun `late text submission is named as late`() {
        val submission = TextSubmission(submitted = true, submissionDate = Clock.System.now())
        show(TextExercise(dueDate = past, studentParticipations = finished(submission)))

        assertStatus(R.string.exercise_result_late_submission)
    }

    @Test
    fun `started quiz shows that the student is participating`() {
        show(QuizExercise(dueDate = future, studentParticipations = started()))

        assertStatus(R.string.exercise_user_participating)
    }

    @Test
    fun `quiz with a submission is submitted`() {
        show(QuizExercise(dueDate = future, studentParticipations = started(QuizSubmission(submitted = true))))

        assertStatus(R.string.exercise_user_submitted)
    }

    @Test
    fun `quiz whose batch has not started is not started`() {
        val batches = listOf(QuizExercise.QuizBatch(id = 1, started = false))
        show(QuizExercise(dueDate = future, quizBatches = batches, studentParticipations = started()))

        assertStatus(R.string.exercise_quiz_not_started)
    }

    @Test
    fun `ended quiz without a submission is missed`() {
        show(QuizExercise(dueDate = past, studentParticipations = started()))

        assertStatus(R.string.exercise_exercise_missed_deadline)
    }

    @Test
    fun `programming exercise without a submission is not submitted after the due date`() {
        show(ProgrammingExercise(dueDate = past, studentParticipations = started()))

        assertStatus(R.string.exercise_exercise_not_submitted)
    }

    @Test
    fun `started programming exercise has no graded result before the due date`() {
        show(ProgrammingExercise(dueDate = future, studentParticipations = started()))

        assertStatus(R.string.exercise_result_no_graded_result)
    }

    @Test
    fun `failed build is named although only the submission knows it`() {
        val result = Result(id = 1, rated = true, score = 0f, assessmentType = Exercise.AssessmentType.AUTOMATIC)
        val submission = ProgrammingSubmission(buildFailed = true, results = listOf(result))
        show(ProgrammingExercise(maxPoints = 10f, dueDate = past, studentParticipations = started(submission)))

        assertContains(R.string.exercise_result_build_failed)
    }

    @Test
    fun `manual result without tests is not named as a build`() {
        val result = Result(id = 1, rated = true, score = 80f, assessmentType = Exercise.AssessmentType.MANUAL)
        val submission = ProgrammingSubmission(results = listOf(result))
        show(ProgrammingExercise(maxPoints = 10f, dueDate = past, studentParticipations = started(submission)))

        assertContains(R.string.exercise_result_manual)
    }

    @Test
    fun `individual due date decides whether the student can still submit`() {
        val participation = StudentParticipation.StudentParticipationImpl(
            testRun = false,
            initializationState = InitializationState.INITIALIZED,
            individualDueDate = future
        )
        show(TextExercise(dueDate = past, studentParticipations = listOf(participation)))

        assertStatus(R.string.exercise_status_dash)
    }

    private fun started(vararg submissions: Submission) = participation(InitializationState.INITIALIZED, submissions.toList())

    private fun finished(vararg submissions: Submission) = participation(InitializationState.FINISHED, submissions.toList())

    private fun participation(state: InitializationState, submissions: List<Submission>) = listOf(
        StudentParticipation.StudentParticipationImpl(
            testRun = false,
            initializationState = state,
            submissions = submissions
        )
    )

    private fun show(exercise: Exercise) {
        val participation = checkNotNull(exercise.getSpecificStudentParticipation(false))
        compose.setContent {
            val status = remember {
                computeTemplateStatus(
                    service = liveParticipationService,
                    exercise = exercise,
                    participation = participation,
                    result = null,
                    showUngradedResults = false,
                    personal = true
                )
            }.collectAsState(initial = ResultTemplateStatus.NoResult).value

            CompositionLocalProvider(LocalTemplateStatusProvider provides { status }) {
                ParticipationStatusUi(modifier = Modifier, exercise = exercise)
            }
        }
    }

    private fun assertStatus(@StringRes text: Int) {
        compose.onNodeWithText(context.getString(text)).assertExists()
    }

    private fun assertContains(@StringRes text: Int) {
        compose.onAllNodesWithText(context.getString(text), substring = true).assertCountEquals(1)
    }
}
