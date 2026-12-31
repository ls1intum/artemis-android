package de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.BetaHintService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.SurveyHintService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What a screen reader announces for the buttons that only consist of an icon.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CoursesOverviewControlsTest : BaseComposeTest() {

    private var sorting by mutableStateOf(CourseSorting.ALPHABETICAL_ASCENDING)

    @Test
    fun `the settings button is named`() {
        show()

        composeTestRule.onNodeWithContentDescription("Settings").assertHasClickAction()
    }

    @Test
    fun `the sort button names the current order and is large enough`() {
        show()

        composeTestRule.onNodeWithContentDescription("Sort courses, currently from A to Z")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.onNodeWithContentDescription("Sort courses, currently from Z to A").assertHasClickAction()
    }

    private fun show() {
        composeTestRule.setContent {
            CoursesOverview(
                modifier = Modifier,
                coursesDataState = DataState.Success(Dashboard()),
                sorting = sorting,
                query = "",
                isBeta = false,
                surveyHintService = NoSurveyHint,
                betaHintService = NoBetaHint,
                onOpenSettings = {},
                onViewCourse = {},
                onClickRegisterForCourse = {},
                onUpdateQuery = {},
                onUpdateSorting = { sorting = it },
                onRequestReloadDashboard = {}
            )
        }
    }

    private object NoSurveyHint : SurveyHintService {
        override val shouldShowSurveyHint: Flow<Boolean> = flowOf(false)

        override suspend fun dismissSurveyHintPermanently() = Unit
    }

    private object NoBetaHint : BetaHintService {
        override val shouldShowBetaHint: Flow<Boolean> = flowOf(false)

        override suspend fun dismissBetaHintPermanently() = Unit
    }
}
