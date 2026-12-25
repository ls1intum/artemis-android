package de.tum.informatics.www1.artemis.native_app.feature.exerciseview

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.home.HandleExerciseStart
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowToast
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseStartResultTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var opened: Long? = null

    @Test
    fun `student is told that the exercise could not be started`() {
        compose.setContent { HandleExerciseStart(CompletableDeferred<Long?>(value = null)) { opened = it } }

        compose.runOnIdle {
            assertNull(opened)
            assertEquals(context.getString(R.string.exercise_view_start_failed), ShadowToast.getTextOfLatestToast())
        }
    }

    @Test
    fun `started exercise is opened without a message`() {
        compose.setContent { HandleExerciseStart(CompletableDeferred(7L)) { opened = it } }

        compose.runOnIdle {
            assertEquals(7L, opened)
            assertNull(ShadowToast.getLatestToast())
        }
    }
}
