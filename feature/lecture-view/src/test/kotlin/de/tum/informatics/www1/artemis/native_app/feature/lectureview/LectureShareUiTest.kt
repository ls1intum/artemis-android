package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import android.app.Application
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.Lecture
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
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
class LectureShareUiTest : BaseComposeTest() {

    private val serverUrl = "https://artemis.tum.de/"

    private val application: Application = ApplicationProvider.getApplicationContext()

    private val shareLectureLabel: String get() = context.getString(UiR.string.share_lecture)

    private val lecture = Lecture(id = 7, title = "Sorting", course = Course(id = 1))

    private val provider = object : ArtemisContextProvider {
        override val stateFlow = MutableStateFlow<ArtemisContext>(
            ArtemisContextImpl.LoggedIn(serverUrl, "token", "alice")
        )

        override fun setCourseId(courseId: Long) {}

        override fun clearCourseId() {}
    }

    @Test
    fun `test GIVEN a loaded lecture of a course WHEN tapping share THEN its title and web link are shared`() {
        setupUi(DataState.Success(lecture))

        composeTestRule.onNodeWithContentDescription(shareLectureLabel).performClick()

        val sharedIntent = sharedIntent()
        assertEquals(Intent.ACTION_SEND, sharedIntent.action)
        assertEquals("text/plain", sharedIntent.type)
        assertEquals(
            "Sorting\n\nhttps://artemis.tum.de/courses/1/lectures/7",
            sharedIntent.getStringExtra(Intent.EXTRA_TEXT)
        )
        assertFalse(sharedIntent.hasExtra(Intent.EXTRA_SUBJECT))
    }

    @Test
    fun `test GIVEN a lecture without a course but a displayed course WHEN tapping share THEN the displayed course is linked`() {
        setupUi(DataState.Success(lecture.copy(course = null)), displayedCourseId = 3)

        composeTestRule.onNodeWithContentDescription(shareLectureLabel).performClick()

        assertEquals(
            "Sorting\n\nhttps://artemis.tum.de/courses/3/lectures/7",
            sharedIntent().getStringExtra(Intent.EXTRA_TEXT)
        )
    }

    @Test
    fun `test GIVEN a lecture with a blank title WHEN tapping share THEN only its web link is shared`() {
        setupUi(DataState.Success(lecture.copy(title = "")))

        composeTestRule.onNodeWithContentDescription(shareLectureLabel).performClick()

        assertEquals("https://artemis.tum.de/courses/1/lectures/7", sharedIntent().getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun `test GIVEN a lecture without a course and a displayed course id of 0 THEN no share icon is shown`() {
        setupUi(DataState.Success(lecture.copy(course = null)), displayedCourseId = 0)

        composeTestRule.onNodeWithContentDescription(shareLectureLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN the lecture is loading THEN no share icon is shown`() {
        setupUi(DataState.Loading())

        composeTestRule.onNodeWithContentDescription(shareLectureLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN a lecture without any course THEN no share icon is shown`() {
        setupUi(DataState.Success(lecture.copy(course = null)))

        composeTestRule.onNodeWithContentDescription(shareLectureLabel).assertDoesNotExist()
    }

    @Test
    fun `test GIVEN no server url yet THEN no share icon is shown`() {
        setupUi(DataState.Success(lecture), serverUrl = "")

        composeTestRule.onNodeWithContentDescription(shareLectureLabel).assertDoesNotExist()
    }

    private fun setupUi(
        lectureDataState: DataState<Lecture>,
        displayedCourseId: Long? = null,
        serverUrl: String = this.serverUrl
    ) {
        composeTestRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalArtemisContextProvider provides provider) {
                    LectureScreen(
                        lectureDataState = lectureDataState,
                        modifier = Modifier,
                        serverUrl = serverUrl,
                        lectureChannel = DataState.Failure(Exception()),
                        lectureUnits = emptyList(),
                        onViewExercise = {},
                        onReloadLecture = {},
                        onUpdateLectureUnitIsComplete = { _, _ -> CompletableDeferred(true) },
                        onSidebarToggle = {},
                        displayedCourseId = displayedCourseId
                    )
                }
            }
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
