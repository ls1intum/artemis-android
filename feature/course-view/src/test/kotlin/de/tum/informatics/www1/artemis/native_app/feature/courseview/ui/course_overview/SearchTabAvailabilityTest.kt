package de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview

import androidx.compose.ui.test.junit4.createComposeRule
import de.tum.informatics.www1.artemis.native_app.core.common.Feature
import de.tum.informatics.www1.artemis.native_app.core.common.FeatureAvailability
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class SearchTabAvailabilityTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var items: List<NavigationItem> = emptyList()

    @After
    fun tearDown() {
        FeatureAvailability.setAvailableFeatures(emptyList())
    }

    private fun setNavigationItems() {
        composeTestRule.setContent {
            items = getNavigationItems(DataState.Success(Course(id = 1, faqEnabled = true)))
        }
    }

    @Test
    fun `the search tab is hidden without the GlobalSearch feature`() {
        FeatureAvailability.setAvailableFeatures(emptyList())
        setNavigationItems()

        composeTestRule.runOnIdle {
            assertFalse(items.contains(NavigationItem.search))
        }
    }

    @Test
    fun `the search tab comes last and appears when the feature arrives after the first composition`() {
        FeatureAvailability.setAvailableFeatures(emptyList())
        setNavigationItems()

        FeatureAvailability.setAvailableFeatures(listOf(Feature.GlobalSearch.rawValue))

        composeTestRule.runOnIdle {
            assertEquals(
                listOf(
                    NavigationItem.exercise,
                    NavigationItem.lecture,
                    NavigationItem.communication,
                    NavigationItem.faq,
                    NavigationItem.search
                ),
                items
            )
        }
    }
}
