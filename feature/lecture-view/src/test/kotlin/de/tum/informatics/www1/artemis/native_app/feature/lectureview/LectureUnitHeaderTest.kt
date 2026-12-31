package de.tum.informatics.www1.artemis.native_app.feature.lectureview

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithContentDescription
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.lecture.lecture_units.LectureUnitText
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.lectureview.lecture_units.LectureUnitHeader
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class LectureUnitHeaderTest : BaseComposeTest() {

    @Test
    fun `the checkbox names the unit that is completed`() {
        composeTestRule.setContent {
            LectureUnitHeader(
                modifier = Modifier,
                lectureUnit = LectureUnitText(id = 1, name = "Loops", completed = true),
                onClickExercise = {},
                onMarkAsCompleted = {},
                onHeaderClick = {}
            )
        }

        composeTestRule.onNodeWithContentDescription("Loops completed").assertIsOn()
    }
}
