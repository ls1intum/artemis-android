package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.list

import android.content.Context
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.navDeepLink
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.CourseNotificationListRoute
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.openNotificationDeeplink
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Where tapping a notification of the list leads, and where back leads from there.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseNotificationDeeplinkNavigationTest {

    private fun createController(): NavHostController {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return NavHostController(context).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
            setViewModelStore(ViewModelStore())
            graph = createGraph(startDestination = "dashboard") {
                composable("dashboard") {}
                composable(
                    route = "course/{courseId}",
                    deepLinks = listOf(navDeepLink { uriPattern = "artemis://courses/{courseId}" })
                ) {}
                composable(
                    route = "post/{courseId}/{conversationId}/{postId}",
                    deepLinks = listOf(navDeepLink { uriPattern = "artemis://courses/{courseId}/{conversationId}/{postId}" })
                ) {}
                composable<CourseNotificationListRoute> {}
            }
            navigate("course/7")
            navigate(CourseNotificationListRoute(7))
        }
    }

    private fun NavHostController.backStackRoutes(): List<String> =
        currentBackStack.value
            .mapNotNull { it.destination.route }
            .filter { !it.startsWith("androidx.navigation") }

    @Test
    fun `a message closes the list and opens on top of the course`() {
        val controller = createController()

        controller.openNotificationDeeplink(7, CommunicationDeeplinks.ToPostById.inAppLink(7, 12, 90037))

        assertEquals(
            listOf("dashboard", "course/{courseId}", "post/{courseId}/{conversationId}/{postId}"),
            controller.backStackRoutes()
        )
        assertEquals("90037", controller.currentBackStackEntry?.arguments?.getString("postId"))
    }

    @Test
    fun `the course the list was opened from is not opened a second time`() {
        val controller = createController()

        controller.openNotificationDeeplink(7, CourseDeeplinks.ToCourse.inAppLink(7))

        assertEquals(listOf("dashboard", "course/{courseId}"), controller.backStackRoutes())
    }

    @Test
    fun `another course is opened on top`() {
        val controller = createController()

        controller.openNotificationDeeplink(7, CourseDeeplinks.ToCourse.inAppLink(8))

        assertEquals(listOf("dashboard", "course/{courseId}", "course/{courseId}"), controller.backStackRoutes())
    }

    @Test
    fun `a link that matches no destination only closes the list`() {
        val controller = createController()

        controller.openNotificationDeeplink(7, "artemis://unknown/destination")

        assertEquals(listOf("dashboard", "course/{courseId}"), controller.backStackRoutes())
    }

    @Test
    fun `a second tap while the list is closing does not leave the course`() {
        val controller = createController()

        controller.openNotificationDeeplink(7, CommunicationDeeplinks.ToPostById.inAppLink(7, 12, 90037))
        controller.openNotificationDeeplink(7, CommunicationDeeplinks.ToPostById.inAppLink(7, 12, 90037))

        assertEquals(
            listOf("dashboard", "course/{courseId}", "post/{courseId}/{conversationId}/{postId}"),
            controller.backStackRoutes()
        )
    }
}
