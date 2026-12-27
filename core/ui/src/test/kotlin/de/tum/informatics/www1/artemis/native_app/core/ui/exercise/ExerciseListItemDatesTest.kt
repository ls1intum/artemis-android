package de.tum.informatics.www1.artemis.native_app.core.ui.exercise

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.participation.StudentParticipation
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.submission.Result
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService
import de.tum.informatics.www1.artemis.native_app.core.websocket.LiveParticipationService.ProgrammingSubmissionStateData
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.toJavaInstant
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
class ExerciseListItemDatesTest {
    @get:Rule
    val koin = KoinTestRule.create {
        modules(module { single<LiveParticipationService> { NoLiveUpdates } })
    }

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a close due date is a full date with its year`() {
        val dueDate = Clock.System.now() + 2.days
        compose.setContent {
            MaterialTheme {
                ExerciseListItem(
                    modifier = Modifier,
                    exercise = TextExercise(id = 1, dueDate = dueDate),
                    onClickExercise = {}
                )
            }
        }

        val fullDate = DateTimeFormatter.ofPattern("MMMM d, uuuu", Locale.ENGLISH)
            .format(dueDate.toJavaInstant().atZone(ZoneId.systemDefault()))
        compose.onNodeWithText(fullDate, useUnmergedTree = true).assertExists()
    }

    @Test
    fun `a result from yesterday is given in days`() {
        showResult(age = 25.hours)

        compose.onNodeWithText("Yesterday", substring = true).assertExists()
    }

    @Test
    fun `an older result is given in weeks`() {
        showResult(age = 15.days)

        compose.onNodeWithText("(2 weeks ago)", substring = true).assertExists()
    }

    @Test
    fun `a result from the year before last is given in years`() {
        showResult(age = 800.days)

        compose.onNodeWithText("(2 years ago)", substring = true).assertExists()
    }

    private fun showResult(age: Duration) {
        val result = Result(id = 1, score = 80f, rated = true, completionDate = Clock.System.now() - age)
        compose.setContent {
            MaterialTheme {
                ExerciseResult(
                    modifier = Modifier,
                    templateStatus = ResultTemplateStatus.HasResult(result),
                    exercise = TextExercise(id = 1, maxPoints = 10f)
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
}
