package de.tum.informatics.www1.artemis.native_app.feature.exercise_view.home

import android.app.Application
import android.content.Intent
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.Exercise
import de.tum.informatics.www1.artemis.native_app.core.model.exercise.TextExercise
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.ExerciseScreenTopAppBar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import de.tum.informatics.www1.artemis.native_app.core.ui.R as UiR

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseShareUiTest : BaseComposeTest() {

    private val serverUrl = "https://artemis.tum.de/"

    private val application: Application = ApplicationProvider.getApplicationContext()

    private val shareExerciseLabel: String get() = context.getString(UiR.string.share_exercise)

    private val exercise = TextExercise(id = 2, title = "Sorting", course = Course(id = 1))

    @Test
    fun `test GIVEN a loaded exercise of a course WHEN tapping share THEN its title and web link are shared`() {
        setupUi(DataState.Success(exercise))

        composeTestRule.onNodeWithContentDescription(shareExerciseLabel).performClick()

        val sharedIntent = sharedIntent()
        assertEquals(Intent.ACTION_SEND, sharedIntent.action)
        assertEquals("text/plain", sharedIntent.type)
        assertEquals(
            "Sorting\n\nhttps://artemis.tum.de/courses/1/exercises/2",
            sharedIntent.getStringExtra(Intent.EXTRA_TEXT)
        )
        assertFalse(sharedIntent.hasExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `test GIVEN an exercise without a title WHEN tapping share THEN only its web link is shared`() {
        assertOnlyWebLinkSharedFor(title = null)
    }

    @Test
    fun `test GIVEN an exercise with a blank title WHEN tapping share THEN only its web link is shared`() {
        assertOnlyWebLinkSharedFor(title = " ")
    }

    @Test
    fun `test GIVEN the exercise is loading THEN no share icon is shown`() {
        setupUi(DataState.Loading())

        composeTestRule.onNodeWithContentDescription(shareExerciseLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN an exercise without a course THEN no share icon is shown`() {
        setupUi(DataState.Success(exercise.copy(course = null)))

        composeTestRule.onNodeWithContentDescription(shareExerciseLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN no server url yet THEN no share icon is shown`() {
        setupUi(DataState.Success(exercise), serverUrl = "")

        composeTestRule.onNodeWithContentDescription(shareExerciseLabel).assertDoesNotExist()
    }

    private fun assertOnlyWebLinkSharedFor(title: String?) {
        setupUi(DataState.Success(exercise.copy(title = title)))

        composeTestRule.onNodeWithContentDescription(shareExerciseLabel).performClick()

        assertEquals("https://artemis.tum.de/courses/1/exercises/2", sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    private fun setupUi(exerciseDataState: DataState<Exercise>, serverUrl: String = this.serverUrl) {
        composeTestRule.setContent {
            ExerciseScreenTopAppBar(
                modifier = Modifier,
                exerciseDataState = exerciseDataState,
                serverUrl = serverUrl,
                showSideBarIcon = false
            )
        }
    }

    private fun sharedIntent(): Intent {
        composeTestRule.waitForIdle()
        val chooser = shadowOf(application).nextStartedActivity
        assertNotNull("No activity was started", chooser)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        return IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java)!!
    }
}
