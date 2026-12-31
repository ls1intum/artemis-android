package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.CodeOfConductSheetHeader
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CodeOfConductSheetHeaderTest : BaseComposeTest() {

    @Test
    fun `the code of conduct has a title and can be closed with a button`() {
        var closed = 0
        composeTestRule.setContent { CodeOfConductSheetHeader(modifier = Modifier, onClose = { closed++ }) }

        composeTestRule.onNodeWithText("Code of Conduct").assert(isHeading())
        composeTestRule.onNodeWithContentDescription("Close").performClick()

        assertEquals(1, closed)
    }
}
