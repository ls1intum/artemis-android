package de.tum.informatics.www1.artemis.native_app.feature.settings.ui

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ButtonEntryLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `a long text leaves the space for the arrow`() {
        val text = "A long text ".repeat(20)
        compose.setContent {
            ButtonEntry(modifier = Modifier.width(300.dp), text = text, onClick = {})
        }

        // 300 dp without the padding of the entry (32 dp), the arrow (24 dp) and the gap in front of it (8 dp)
        val width = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().width
        assertTrue(width <= 236.dp, "The text takes $width")
    }
}
