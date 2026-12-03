package de.tum.informatics.www1.artemis.native_app.feature.login

import android.annotation.SuppressLint
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.coreTestModules
import de.tum.informatics.www1.artemis.native_app.feature.push.pushModule
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.test.KoinTest
import org.koin.test.KoinTestRule
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class PendingLoginDestinationTest : KoinTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @get:Rule
    val koinTestRule = KoinTestRule.create {
        androidContext(InstrumentationRegistry.getInstrumentation().context)
        modules(coreTestModules)
        modules(loginModule, pushModule)
    }

    @After
    fun tearDown() {
        PendingLoginDestination.destination.value = null
    }

    @Test
    fun `deep link opened during the login is taken over without restarting the login`() {
        lateinit var navController: NavHostController
        composeTestRule.setContent {
            navController = rememberNavController()
            NavHost(
                navController = navController,
                startDestination = LoginScreenRoute(nextDestination = "artemis://courses/3")
            ) {
                loginNavGraph(onFinishedLoginFlow = { }, onRequestOpenSettings = { })
            }
        }
        composeTestRule.waitForIdle()

        // The LoginViewModel lives in the nested navigation of this entry (AccountUi). It, and a running login,
        // are only kept as long as this entry is neither replaced nor recreated, which is what is checked below.
        val loginEntry = navController.currentBackStackEntry!!
        val viewModels = viewModelsOf(loginEntry)
        assertTrue(viewModels.isNotEmpty())

        PendingLoginDestination.destination.value = "artemis://courses/3/messages?conversationId=275"
        composeTestRule.waitForIdle()

        // Taken over as next destination by the login destination, which is neither replaced nor recreated.
        assertNull(PendingLoginDestination.destination.value)
        assertEquals(
            "artemis://courses/3/messages?conversationId=275",
            loginEntry.savedStateHandle.get<String>(LOGIN_CONTINUATION_KEY)
        )
        assertSame(loginEntry, navController.currentBackStackEntry)
        val viewModelsAfter = viewModelsOf(loginEntry)
        assertEquals(viewModels.keys, viewModelsAfter.keys)
        viewModels.forEach { (key, viewModel) -> assertSame(viewModel, viewModelsAfter[key]) }
    }

    @SuppressLint("RestrictedApi")
    private fun viewModelsOf(entry: NavBackStackEntry): Map<String, ViewModel?> =
        entry.viewModelStore.keys().filterIsInstance<String>().associateWith { key -> entry.viewModelStore[key] }
}
