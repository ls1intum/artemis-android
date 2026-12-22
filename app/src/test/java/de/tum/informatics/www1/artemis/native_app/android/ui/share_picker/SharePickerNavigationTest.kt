package de.tum.informatics.www1.artemis.native_app.android.ui.share_picker

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModelStore
import androidx.navigation.NavDeepLinkRequest
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.navigation.navOptions
import androidx.navigation.toRoute
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.ui.NavigationBoundaryTestApplication
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.DashboardScreenRoute
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Where the links of the share picker lead, and where the picker leaves to.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
@Category(UnitTest::class)
class SharePickerNavigationTest {

    @After
    fun stopTestServices() {
        org.koin.core.context.stopKoin()
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun createController(): NavHostController = NavHostController(context).apply {
        navigatorProvider.addNavigator(ComposeNavigator())
        setViewModelStore(ViewModelStore())
        graph = createGraph(startDestination = DashboardScreenRoute) {
            composable<DashboardScreenRoute> {}
            sharePicker(navController = this@apply)
            composable(
                route = "communication/{courseId}?conversationId={conversationId}",
                deepLinks = CommunicationDeeplinks.ToCourseCommunication.generateLinks()
            ) {}
        }
    }

    /**
     * The picker alone, as a cold start may leave it.
     */
    private fun NavHostController.openWithoutScreenBelow(uri: Uri) {
        navigate(
            NavDeepLinkRequest.Builder.fromUri(uri).build(),
            navOptions { popUpTo(graph.id) { inclusive = true } }
        )
    }

    private fun link(requestId: String) = CommunicationDeeplinks.ToSharePicker.inAppLink(requestId).toUri()

    /**
     * The requests that wait for their picker, of the login that is signed in.
     */
    private val waitingRequests = setOf("a", "b")

    private fun NavHostController.openPicker(uri: Uri): Boolean = navigateToSharePicker(uri) { it in waitingRequests }

    /**
     * A link without a request, of a request that is not waiting, and of a request of another login, which the queue
     * does not count as waiting either.
     */
    private val linksThatOpenNoPicker = listOf(
        "missing" to "artemis://share-picker".toUri(),
        "unknown" to link("unknown"),
        "foreign" to link("foreign")
    )

    private fun NavHostController.screens(): List<String> =
        currentBackStack.value
            .filter { it.destination !is NavGraph }
            .map { entry ->
                when {
                    entry.destination.hasRoute<DashboardScreenRoute>() -> "dashboard"
                    entry.destination.hasRoute<SharePickerCourses>() -> "courses " + entry.toRoute<SharePickerCourses>().requestId
                    entry.destination.hasRoute<SharePickerConversations>() -> entry.toRoute<SharePickerConversations>()
                        .let { "conversations ${it.requestId} ${it.courseId}" }
                    else -> "communication " + entry.arguments?.getString("courseId") + " " +
                        entry.arguments?.getString("conversationId")
                }
            }

    @Test
    fun `the picker link opens the course step of its request above the dashboard`() {
        val controller = createController()

        assertTrue(controller.openPicker(link("a")))

        assertEquals(listOf("dashboard", "courses a"), controller.screens())
    }

    @Test
    fun `the picker link of a cold start opens the course step`() {
        val controller = createController()

        controller.handleDeepLink(Intent(Intent.ACTION_VIEW, link("a")))

        assertEquals("courses a", controller.screens().last())
    }

    @Test
    fun `the link of the request that is shown already adds no second picker`() {
        val controller = createController()
        controller.openPicker(link("a"))
        assertTrue(controller.openPicker(link("a")))
        assertEquals(listOf("dashboard", "courses a"), controller.screens())

        controller.navigate(SharePickerConversations("a", 3))
        assertTrue(controller.openPicker(link("a")))

        assertEquals(listOf("dashboard", "courses a", "conversations a 3"), controller.screens())
    }

    @Test
    fun `the link of a request whose picker lies under another screen brings its last step back`() {
        val controller = createController()
        controller.openPicker(link("a"))
        controller.navigate(CommunicationDeeplinks.ToCourseCommunication.inAppLink(5, 7).toUri())

        assertTrue(controller.openPicker(link("a")))
        assertEquals(listOf("dashboard", "courses a"), controller.screens())

        controller.navigate(SharePickerConversations("a", 3))
        controller.navigate(CommunicationDeeplinks.ToCourseCommunication.inAppLink(5, 7).toUri())

        assertTrue(controller.openPicker(link("a")))
        assertEquals(listOf("dashboard", "courses a", "conversations a 3"), controller.screens())
    }

    @Test
    fun `a link that opens no picker leaves the picker on top as it is`() {
        linksThatOpenNoPicker.forEach { (case, uri) ->
            val controller = createController()
            controller.openPicker(link("a"))
            assertTrue(case, controller.openPicker(uri))
            assertEquals(case, listOf("dashboard", "courses a"), controller.screens())

            controller.navigate(SharePickerConversations("a", 3))
            assertTrue(case, controller.openPicker(uri))
            assertEquals(case, listOf("dashboard", "courses a", "conversations a 3"), controller.screens())
        }
    }

    @Test
    fun `a link that opens no picker leaves a buried picker and the screens above it as they are`() {
        linksThatOpenNoPicker.forEach { (case, uri) ->
            val controller = createController()
            controller.openPicker(link("a"))
            controller.navigate(SharePickerConversations("a", 3))
            controller.navigate(CommunicationDeeplinks.ToCourseCommunication.inAppLink(5, 7).toUri())

            assertTrue(case, controller.openPicker(uri))

            assertEquals(case, listOf("dashboard", "courses a", "conversations a 3", "communication 5 7"), controller.screens())
        }
    }

    @Test
    fun `the link of another waiting request replaces a buried picker`() {
        val controller = createController()
        controller.openPicker(link("a"))
        controller.navigate(CommunicationDeeplinks.ToCourseCommunication.inAppLink(5, 7).toUri())

        assertTrue(controller.openPicker(link("b")))

        assertEquals(listOf("dashboard", "courses b"), controller.screens())
    }

    @Test
    fun `the link of another request replaces the picker`() {
        val controller = createController()
        controller.openPicker(link("a"))
        controller.navigate(SharePickerConversations("a", 3))

        controller.openPicker(link("b"))

        assertEquals(listOf("dashboard", "courses b"), controller.screens())
    }

    @Test
    fun `other links and a picker link without a request are no picker links to open`() {
        val controller = createController()

        assertFalse(controller.openPicker("artemis://courses/3/communication".toUri()))
        assertTrue(controller.openPicker("artemis://share-picker".toUri()))

        assertEquals(listOf("dashboard"), controller.screens())
    }

    @Test
    fun `leaving the picker returns to the screen below it`() {
        val controller = createController()
        controller.openPicker(link("a"))
        controller.navigate(SharePickerConversations("a", 3))

        controller.leaveSharePicker()

        assertEquals(listOf("dashboard"), controller.screens())
    }

    @Test
    fun `leaving a picker without a screen below opens the dashboard`() {
        val controller = createController()
        controller.openWithoutScreenBelow(link("a"))
        assertEquals(listOf("courses a"), controller.screens())

        controller.leaveSharePicker()

        assertEquals(listOf("dashboard"), controller.screens())
    }

    @Test
    fun `the picked conversation replaces the picker`() {
        val controller = createController()
        controller.openPicker(link("a"))
        controller.navigate(SharePickerConversations("a", 3))

        controller.openSharedConversation(courseId = 3, conversationId = 11)

        assertEquals(listOf("dashboard", "communication 3 11"), controller.screens())
    }

    @Test
    fun `the picked conversation of a picker without a screen below opens above the dashboard`() {
        val controller = createController()
        controller.openWithoutScreenBelow(link("a"))

        controller.openSharedConversation(courseId = 3, conversationId = 11)

        assertEquals(listOf("dashboard", "communication 3 11"), controller.screens())
    }
}
