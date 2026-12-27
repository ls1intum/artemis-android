package de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar

import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalWindowSizeClassProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.WindowSizeClassProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AdaptiveNavigationIconTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var backClicks = 0
    private var sidebarClicks = 0

    @Test
    fun `a tablet screen without a sidebar shows the back button`() {
        setIcon(onSidebarToggle = null)

        composeRule.onAllNodesWithContentDescription("Back").assertCountEquals(1)
        composeRule.onNode(hasClickAction()).performClick()
        assertEquals(1, backClicks)
    }

    @Test
    fun `a tablet screen with a sidebar shows the sidebar button`() {
        setIcon(onSidebarToggle = { sidebarClicks++ })

        composeRule.onNode(hasClickAction()).performClick()
        assertEquals(1, sidebarClicks)
        assertEquals(0, backClicks)
    }

    private fun setIcon(onSidebarToggle: (() -> Unit)?) {
        val tablet = object : WindowSizeClassProvider {
            @Composable
            override fun provideWindowSizeClass() = WindowSizeClass.calculateFromSize(DpSize(1000.dp, 900.dp))
        }
        composeRule.setContent {
            CompositionLocalProvider(LocalWindowSizeClassProvider provides tablet) {
                AdaptiveNavigationIcon(
                    onSidebarToggle = onSidebarToggle,
                    onNavigateBack = { backClicks++ }
                )
            }
        }
    }
}
