package de.tum.informatics.www1.artemis.native_app.core.ui.compose

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * What a screen reader announces for controls that only consist of an icon.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ControlDescriptionTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `notification button is named`() {
        compose.setContent { NotificationButton {} }

        compose.onNodeWithContentDescription(context.getString(R.string.notification_button_description))
            .assertHasClickAction()
    }

    @Test
    fun `round checkbox announces its name, role and state`() {
        var checked by mutableStateOf(false)
        compose.setContent {
            RoundGreenCheckbox(checked = checked, onCheckedChange = { checked = it }, description = "Completed")
        }

        val checkbox = compose.onNodeWithContentDescription("Completed")
        checkbox.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        checkbox.assertIsOff()

        checkbox.performClick()

        checkbox.assertIsOn()
    }
}
