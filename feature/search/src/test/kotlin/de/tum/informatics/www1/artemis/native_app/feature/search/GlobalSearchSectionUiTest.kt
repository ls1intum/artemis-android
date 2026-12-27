package de.tum.informatics.www1.artemis.native_app.feature.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchFilter
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultDto
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultMetadata
import de.tum.informatics.www1.artemis.native_app.feature.search.model.SearchResultTarget
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.GlobalSearchSection
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.TEST_TAG_SEARCH_FILTER_TOKEN
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.testTagForSearchFilterTile
import de.tum.informatics.www1.artemis.native_app.feature.search.ui.testTagForSearchResult
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class GlobalSearchSectionUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val exercise = SearchResultDto(
        id = "12",
        type = "exercise",
        title = "Sorting",
        metadata = SearchResultMetadata(courseId = 3, courseName = "EIST")
    )
    private val lectureUnit = SearchResultDto(
        id = "99",
        type = "lecture_unit",
        title = "Slides",
        metadata = SearchResultMetadata(courseId = 3, lectureId = 7)
    )
    private val faq = SearchResultDto(
        id = "5",
        type = "faq",
        title = "Late submissions",
        metadata = SearchResultMetadata(courseId = 4)
    )
    private val channel = SearchResultDto(
        id = "21",
        type = "channel",
        title = "general",
        metadata = SearchResultMetadata(courseId = 4)
    )

    private fun setSection(
        query: String,
        results: List<SearchResultDto>,
        isSearchTermTooShort: Boolean = false,
        onClickResult: (SearchResultTarget) -> Unit = {}
    ) {
        composeTestRule.setContent {
            var selectedFilter by remember { mutableStateOf<SearchFilter?>(null) }
            GlobalSearchSection(
                query = query,
                selectedFilter = selectedFilter,
                results = DataState.Success(results),
                isLoading = false,
                isSearchTermTooShort = isSearchTermTooShort,
                onSelectFilter = { selectedFilter = it },
                onRequestReload = {},
                onClickResult = onClickResult
            )
        }
    }

    @Test
    fun `a too short term shows a hint instead of the previous results`() {
        setSection(query = "so", results = listOf(exercise), isSearchTermTooShort = true)

        composeTestRule.onNodeWithText("Enter at least 3 characters.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sorting").assertDoesNotExist()
    }

    @Test
    fun `tiles show for an empty term and a tapped tile becomes a removable token`() {
        setSection(query = "", results = emptyList())

        composeTestRule.onNodeWithTag(testTagForSearchFilterTile(SearchFilter.Lectures)).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_SEARCH_FILTER_TOKEN).assertIsDisplayed()
        composeTestRule.onNodeWithTag(testTagForSearchFilterTile(SearchFilter.Exercises)).assertDoesNotExist()

        composeTestRule.onNodeWithTag(TEST_TAG_SEARCH_FILTER_TOKEN).performClick()

        composeTestRule.onNodeWithTag(TEST_TAG_SEARCH_FILTER_TOKEN).assertDoesNotExist()
        composeTestRule.onNodeWithTag(testTagForSearchFilterTile(SearchFilter.Exercises)).assertIsDisplayed()
    }

    @Test
    fun `tiles are hidden once a term is entered`() {
        setSection(query = "sorting", results = listOf(exercise))

        composeTestRule.onNodeWithTag(testTagForSearchFilterTile(SearchFilter.Exercises)).assertDoesNotExist()
    }

    @Test
    fun `tapping a result opens its target`() {
        val clicked = mutableListOf<SearchResultTarget>()
        setSection(query = "abc", results = listOf(exercise, lectureUnit, faq, channel)) { clicked += it }

        composeTestRule.onNodeWithTag(testTagForSearchResult(exercise)).performClick()
        composeTestRule.onNodeWithTag(testTagForSearchResult(lectureUnit)).performClick()
        composeTestRule.onNodeWithTag(testTagForSearchResult(faq)).performClick()
        composeTestRule.onNodeWithTag(testTagForSearchResult(channel)).performClick()

        assertEquals(
            listOf(
                SearchResultTarget.Exercise(courseId = 3, exerciseId = 12),
                SearchResultTarget.Lecture(courseId = 3, lectureId = 7),
                SearchResultTarget.Faq(courseId = 4),
                SearchResultTarget.Conversation(courseId = 4, conversationId = 21)
            ),
            clicked
        )
    }

    @Test
    @Config(qualifiers = "de-rDE")
    fun `points have the decimal separator of the language`() {
        val exerciseWithHalfPoints = exercise.copy(metadata = SearchResultMetadata(courseId = 3, points = 10.5))
        setSection(query = "sorting", results = listOf(exerciseWithHalfPoints))

        composeTestRule.onNodeWithText("10,5 Punkte").assertIsDisplayed()
    }

    @Test
    fun `an empty result shows the no results message`() {
        setSection(query = "nothing", results = emptyList())

        composeTestRule.onNodeWithText("No Results").assertIsDisplayed()
    }
}
