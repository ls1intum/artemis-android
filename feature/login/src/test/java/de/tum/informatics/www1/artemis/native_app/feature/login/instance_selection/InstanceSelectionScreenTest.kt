package de.tum.informatics.www1.artemis.native_app.feature.login.instance_selection

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToNode
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.defaults.ArtemisInstances
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class InstanceSelectionScreenTest : BaseComposeTest() {

    @Test
    fun `the chosen server is marked`() {
        show(selectedServerUrl = ArtemisInstances.TumArtemis.serverUrl)

        composeTestRule.onNodeWithText(context.getString(ArtemisInstances.TumArtemis.name)).assertIsSelected()
        scrollTo(CUSTOM_INSTANCE)
        composeTestRule.onNodeWithText(CUSTOM_INSTANCE).assertIsNotSelected()
    }

    @Test
    fun `the custom instance is marked for a server that is not in the list`() {
        show(selectedServerUrl = "https://artemis.example.org/")

        composeTestRule.onNodeWithText(context.getString(ArtemisInstances.TumArtemis.name)).assertIsNotSelected()
        scrollTo(CUSTOM_INSTANCE)
        composeTestRule.onNodeWithText(CUSTOM_INSTANCE).assertIsSelected()
    }

    private fun scrollTo(text: String) {
        composeTestRule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    private fun show(selectedServerUrl: String) {
        composeTestRule.setContent {
            InstanceSelectionScreen(
                modifier = Modifier,
                availableInstances = ArtemisInstances.instances,
                selectedServerUrl = selectedServerUrl,
                onSelectArtemisInstance = {},
                onRequestOpenCustomInstanceSelection = {}
            )
        }
    }

    private companion object {
        const val CUSTOM_INSTANCE = "Custom Instance"
    }
}
