package de.tum.informatics.www1.artemis.native_app.feature.dashboard

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.BetaHintService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.SurveyHintService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.CourseSorting
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.CoursesOverview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class DashboardGlobalSearchTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val betaHintService = object : BetaHintService {
        override val shouldShowBetaHint: Flow<Boolean> = flowOf(false)
        override suspend fun dismissBetaHintPermanently() {}
    }

    private val surveyHintService = object : SurveyHintService {
        override val shouldShowSurveyHint: Flow<Boolean> = flowOf(false)
        override suspend fun dismissSurveyHintPermanently() {}
    }

    private fun setDashboard(query: String, isGlobalSearchAvailable: Boolean) {
        composeTestRule.setContent {
            CoursesOverview(
                modifier = Modifier,
                coursesDataState = DataState.Success(Dashboard()),
                sorting = CourseSorting.entries.first(),
                query = query,
                isBeta = false,
                surveyHintService = surveyHintService,
                betaHintService = betaHintService,
                onOpenSettings = {},
                onViewCourse = {},
                onClickRegisterForCourse = {},
                onUpdateQuery = {},
                onUpdateSorting = {},
                onRequestReloadDashboard = {},
                isGlobalSearchAvailable = isGlobalSearchAvailable,
                globalSearch = { modifier ->
                    Text(modifier = modifier.testTag(TEST_TAG_GLOBAL_SEARCH), text = "Global search")
                }
            )
        }
    }

    @Test
    fun `the global search shows for a term that matches no course`() {
        setDashboard(query = "linear algebra", isGlobalSearchAvailable = true)

        composeTestRule.onNodeWithTag(TEST_TAG_GLOBAL_SEARCH).assertIsDisplayed()
    }

    @Test
    fun `the global search is absent without the GlobalSearch feature`() {
        setDashboard(query = "linear algebra", isGlobalSearchAvailable = false)

        composeTestRule.onNodeWithTag(TEST_TAG_GLOBAL_SEARCH).assertDoesNotExist()
    }

    @Test
    fun `the global search is absent while the search field is empty and not focused`() {
        setDashboard(query = "", isGlobalSearchAvailable = true)

        composeTestRule.onNodeWithTag(TEST_TAG_GLOBAL_SEARCH).assertDoesNotExist()
    }

    private companion object {
        const val TEST_TAG_GLOBAL_SEARCH = "TEST_TAG_GLOBAL_SEARCH"
    }
}
