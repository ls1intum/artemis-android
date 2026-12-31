package de.tum.informatics.www1.artemis.native_app.feature.courseview

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.QuizExercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.ui.common.course.CourseSearchConfiguration
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.CourseUiScreen
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class QuizTrainingButtonTest : BaseComposeTest() {

    private val openedTrainings = mutableListOf<Pair<Long, Int>>()

    private val quizTrainingText get() = context.getString(R.string.course_quiz_training)

    @Test
    fun `offers quiz training in a course with a quiz`() {
        setupUi(DataState.Success(course(TextExercise(id = 1), QuizExercise(id = 2))))

        composeTestRule.onNodeWithText(quizTrainingText).assertIsDisplayed().performClick()

        assertEquals(listOf(COURSE_ID to 1), openedTrainings)
    }

    @Test
    fun `offers no quiz training in a course without a quiz`() {
        setupUi(DataState.Success(course(TextExercise(id = 1))))

        composeTestRule.onNodeWithText(quizTrainingText).assertDoesNotExist()
    }

    private fun course(vararg exercises: Exercise) = Course(
        id = COURSE_ID,
        title = "Course",
        exercises = exercises.toList()
    )

    private fun setupUi(courseDataState: DataState<Course>) {
        composeTestRule.setContent {
            CourseUiScreen(
                modifier = Modifier,
                courseId = COURSE_ID,
                lectureSearchConfiguration = CourseSearchConfiguration.DisabledSearch,
                collapsingContentState = CollapsingContentState(),
                exerciseSearchConfiguration = CourseSearchConfiguration.DisabledSearch,
                courseDataState = courseDataState,
                exercisesTimeFrameDataState = DataState.Loading(),
                lecturesTimeFrameDataState = DataState.Loading(),
                onNavigateToExercise = {},
                onNavigateToTextExerciseParticipation = { _, _ -> },
                onParticipateInQuiz = { _, _ -> },
                onNavigateToExerciseResultView = {},
                onClickViewQuizResults = { _, _ -> },
                onQuizTraining = { courseId, precision -> openedTrainings += courseId to precision },
                onNavigateToLecture = {},
                onClickStartTextExercise = {},
                onNavigateToFaq = {},
                onOpenIrisDestination = {},
                onNavigateToIrisChat = { _, _ -> },
                onOpenAiExperience = {},
                onNavigateBack = {},
                onReloadCourse = {},
                onNavigateNotificationSection = {},
                onNavigateToSearchResult = {}
            )
        }
    }

    private companion object {
        const val COURSE_ID = 5L
    }
}
