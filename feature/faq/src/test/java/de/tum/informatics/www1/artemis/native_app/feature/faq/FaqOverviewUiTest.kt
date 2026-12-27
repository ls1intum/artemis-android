package de.tum.informatics.www1.artemis.native_app.feature.faq

import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.Faq
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.FaqCategory
import de.tum.informatics.www1.artemis.native_app.feature.faq.repository.data.FaqState
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.overview.FaqOverviewUi
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.overview.FaqOverviewViewModel
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.overview.testTagForFaq
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.shared.testTagForCategoryColorfulChip
import de.tum.informatics.www1.artemis.native_app.feature.faq.ui.shared.testTagForCategoryFilterChip
import de.tum.informatics.www1.artemis.native_app.feature.faq_test.FaqRepositoryMock
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class FaqOverviewUiTest : BaseComposeTest() {

    private val category1 = FaqCategory(
        color = Color.valueOf(0),
        name = "Category1"
    )

    private val category2 = FaqCategory(
        color = Color.valueOf(0),
        name = "Category2"
    )

    private val faq1 = Faq(
        id = 1,
        questionTitle = "Title1",
        questionAnswer = "Answer1",
        categories = listOf(category1),
        faqState = FaqState.ACCEPTED
    )

    private val faq2 = Faq(
        id = 2,
        questionTitle = "Title2",
        questionAnswer = "Answer2",
        categories = listOf(category2),
        faqState = FaqState.ACCEPTED
    )

    @Test
    fun `test GIVEN faqs WHEN displaying the overview THEN the title and description should be visible`() {
        setupUiAndViewModel(listOf(faq1))

        faq1.assertIsVisible()
    }

    @Test
    fun `test GIVEN faqs WHEN searching THEN only faqs matching the search should be visible`() {
        val viewModel = setupUiAndViewModel(listOf(faq1, faq2))

        faq1.assertIsVisible()
        faq2.assertIsVisible()

        viewModel.updateQuery(faq1.questionTitle)

        faq1.assertIsVisible()
        faq2.assertIsHidden()

        viewModel.updateQuery(faq2.questionAnswer)

        faq1.assertIsHidden()
        faq2.assertIsVisible()
    }

    @Test
    fun `test GIVEN faqs WHEN searching with spaces around the query THEN the spaces are ignored`() {
        val viewModel = setupUiAndViewModel(listOf(faq1, faq2))

        viewModel.updateQuery(" title1 ")

        faq1.assertIsVisible()
        faq2.assertIsHidden()

        viewModel.updateQuery(" answer2 ")

        faq1.assertIsHidden()
        faq2.assertIsVisible()
    }

    @Test
    fun `test GIVEN faqs with categories WHEN displaying the overview THEN the categories are displayed`() {
        setupUiAndViewModel(listOf(faq1, faq2))

        val testTag1 = testTagForCategoryColorfulChip(category1)
        composeTestRule.onNodeWithTag(testTag1).assertExists()

        val testTag2 = testTagForCategoryColorfulChip(category2)
        composeTestRule.onNodeWithTag(testTag2).assertExists()
    }

    @Test
    fun `test GIVEN faqs with categories WHEN filtering by a category THEN only faqs matching the category should be visible`() {
        setupUiAndViewModel(listOf(faq1, faq2))

        val filterTestTag = testTagForCategoryFilterChip(category1)
        composeTestRule.onNodeWithTag(filterTestTag)
            .assertIsDisplayed()
            .performClick()

        faq1.assertIsVisible()
        faq2.assertIsHidden()
    }

    @Test
    fun `test GIVEN faqs with categories WHEN searching for a category THEN only its faqs are visible`() {
        val viewModel = setupUiAndViewModel(listOf(faq1, faq2))

        viewModel.updateQuery("category2")

        faq1.assertIsHidden()
        faq2.assertIsVisible()
    }

    @Test
    fun `test GIVEN an answer with markdown WHEN displaying the overview THEN its plain text is shown`() {
        setupUiAndViewModel(listOf(faq1.copy(questionAnswer = "Use **bold** text.<br>See [the guide](https://a.test).\n\n- One")))

        composeTestRule.onNodeWithText("Use bold text.\nSee the guide.\nOne", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("Read more", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun setupUiAndViewModel(
        faqs: List<Faq>
    ): FaqOverviewViewModel {
        val viewModel = FaqOverviewViewModel(
            faqRepository = FaqRepositoryMock(faqs = faqs),
            coroutineContext = testDispatcher
        )

        composeTestRule.setContent {
            FaqOverviewUi(
                viewModel = viewModel,
                collapsingContentState = CollapsingContentState(),
                onNavigateToFaq = {},
                selectedFaqId = null
            )
        }
        return viewModel
    }

    private fun Faq.assertIsVisible() {
        composeTestRule.onNodeWithTag(testTagForFaq(this)).assertIsDisplayed()
    }

    private fun Faq.assertIsHidden() {
        composeTestRule.onNodeWithTag(testTagForFaq(this)).assertDoesNotExist()
    }
}