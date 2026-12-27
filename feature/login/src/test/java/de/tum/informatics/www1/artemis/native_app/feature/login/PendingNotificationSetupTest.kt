package de.tum.informatics.www1.artemis.native_app.feature.login

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.coreTestModules
import de.tum.informatics.www1.artemis.native_app.feature.push.pushModule
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.test.KoinTest
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PendingNotificationSetupTest : KoinTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(InstrumentationRegistry.getInstrumentation().context)
        modules(coreTestModules)
        modules(loginModule, pushModule)
    }

    @Test
    fun `a pending setup is shown without a login and continues with the link`() {
        val link = "artemis://courses/3"
        val finishedWith = mutableListOf<String?>()
        composeTestRule.setContent {
            NavHost(
                navController = rememberNavController(),
                startDestination = LoginScreenRoute(nextDestination = link, isNotificationSetupPending = true)
            ) {
                loginNavGraph(onFinishedLoginFlow = { finishedWith += it }, onRequestOpenSettings = { })
            }
        }

        composeTestRule.onNodeWithText("Notification configuration").assertIsDisplayed()
        composeTestRule.onNodeWithText("Continue", useUnmergedTree = true).performClick()

        composeTestRule.waitUntil(timeoutMillis = 10_000) { finishedWith.isNotEmpty() }
        assertEquals(listOf<String?>(link), finishedWith)
    }
}
