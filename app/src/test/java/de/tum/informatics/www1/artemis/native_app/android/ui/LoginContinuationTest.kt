package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.R as CoreUiR
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.DashboardScreenRoute
import de.tum.informatics.www1.artemis.native_app.feature.login.LoginScreenRoute
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/**
 * Where the login flow ends up for a link that the login was started for, and where back leads from there.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
@Category(UnitTest::class)
class LoginContinuationTest {

    @After
    fun stopTestServices() {
        org.koin.core.context.stopKoin()
    }

    private fun createController(): NavHostController {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return NavHostController(context).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
            setViewModelStore(ViewModelStore())
            graph = createGraph(startDestination = LoginScreenRoute(nextDestination = null)) {
                composable<LoginScreenRoute> {}
                composable<DashboardScreenRoute> {}
                composable(
                    route = "course/{courseId}",
                    deepLinks = listOf(
                        androidx.navigation.navDeepLink { uriPattern = "artemis://courses/{courseId}/communication" }
                    )
                ) {}
            }
        }
    }

    private fun NavHostController.backStackRoutes(): List<String> =
        currentBackStack.value
            .mapNotNull { it.destination.route }
            .filter { !it.startsWith("androidx.navigation") }

    @Test
    fun `back from the continuation ends on the dashboard and not on the login`() {
        val controller = createController()

        controller.navigateToContinuationAfterLogin("artemis://courses/3/communication")

        assertTrue(controller.currentDestination?.route.orEmpty().startsWith("course/"))
        assertEquals("3", controller.currentBackStackEntry?.arguments?.getString("courseId"))
        val routes = controller.backStackRoutes()
        assertEquals("Back stack: $routes", 2, routes.size)
        assertTrue("Back stack: $routes", routes.first().contains("DashboardScreenRoute"))

        assertTrue(controller.popBackStack())
        assertTrue(controller.currentDestination?.route.orEmpty().contains("DashboardScreenRoute"))
        assertTrue(controller.backStackRoutes().none { it.contains("LoginScreenRoute") })
    }

    @Test
    fun `a link that matches no destination leaves the dashboard open`() {
        val controller = createController()

        controller.navigateToContinuationAfterLogin("artemis://unknown/destination")

        assertTrue(controller.currentDestination?.route.orEmpty().contains("DashboardScreenRoute"))
        assertEquals(1, controller.backStackRoutes().size)
        assertEquals(
            ApplicationProvider.getApplicationContext<Context>().getString(CoreUiR.string.link_cannot_be_opened),
            ShadowToast.getTextOfLatestToast()
        )
    }
}
