package de.tum.informatics.www1.artemis.native_app.feature.exercise_view

import android.net.Uri
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseViewMode
import de.tum.informatics.www1.artemis.native_app.feature.exerciseview.ExerciseViewModeNavType
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ExerciseViewModeRouteTest {

    @Test
    fun `every view mode is kept in the route`() {
        val viewModes = listOf(
            ExerciseViewMode.Overview,
            ExerciseViewMode.TextParticipation(participationId = 123),
            ExerciseViewMode.ViewResult
        )

        val restored = viewModes.map { viewMode ->
            ExerciseViewModeNavType.parseValue(Uri.decode(ExerciseViewModeNavType.serializeAsValue(viewMode)))
        }

        assertEquals(viewModes, restored)
    }
}
