package de.tum.informatics.www1.artemis.native_app.core.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class BasicSearchTextFieldTest {
    @get:Rule
    val compose = createComposeRule()

    /** What the field gets to see. The tests decide when it follows the reported text. */
    private var query by mutableStateOf("")
    private val reported = mutableListOf<String>()

    @Test
    fun `a late older query does not replace the text typed since`() {
        show()
        listOf("s", "o", "r").forEach { field.performTextInput(it) }

        receive("so")
        assertFieldText("sor")

        field.performTextInput("t")
        assertFieldText("sort")

        receive("sor")
        receive("sort")
        assertFieldText("sort")
        assertEquals(listOf("s", "so", "sor", "sort"), reported)
    }

    @Test
    fun `a query changed from outside replaces the text`() {
        show()
        field.performTextInput("sort")
        receive("sort")

        receive("")
        assertFieldText("")

        receive("search")
        assertFieldText("search")
    }

    @Test
    fun `the clear button is named and clears the field at once`() {
        show()
        field.performTextInput("sort")
        receive("sort")

        compose.onNodeWithContentDescription("Clear search").performClick()

        assertEquals("", reported.last())
        assertFieldText("")
    }

    private val field get() = compose.onNodeWithTag(TAG)

    private fun assertFieldText(expected: String) {
        val text = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals(expected, text)
    }

    private fun receive(newQuery: String) {
        query = newQuery
        compose.waitForIdle()
    }

    private fun show() {
        compose.setContent {
            MaterialTheme {
                BasicSearchTextField(
                    hint = "Search",
                    query = query,
                    testTag = TAG,
                    updateQuery = { reported += it }
                )
            }
        }
    }

    private companion object {
        const val TAG = "search"
    }
}
