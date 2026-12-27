package de.tum.informatics.www1.artemis.native_app.feature.metis.codeofconduct.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AcceptCodeOfConductScrollHintTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the arrow stays below the text and disappears at the button`() {
        compose.setContent {
            MaterialTheme {
                AcceptCodeOfConductUi(
                    modifier = Modifier.fillMaxSize(),
                    codeOfConductText = List(100) { "Paragraph $it" }.joinToString("\n\n"),
                    responsibleUsers = emptyList(),
                    onRequestAccept = { CompletableDeferred(true) }
                )
            }
        }

        val text = compose.onNode(hasScrollAction()).getBoundsInRoot()
        val arrow = compose.onNodeWithTag(TEST_TAG_SCROLL_HINT).getBoundsInRoot()
        assertTrue(arrow.top >= text.bottom, "The arrow at ${arrow.top} covers the text that ends at ${text.bottom}")

        compose.onNodeWithText("Accept", substring = true).performScrollTo()
        compose.onNodeWithTag(TEST_TAG_SCROLL_HINT).assertDoesNotExist()
    }
}
