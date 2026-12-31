package de.tum.informatics.www1.artemis.native_app.feature.courseview

import android.content.Context
import android.net.Uri
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.composable
import androidx.navigation.createGraph
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.IncomingLinkNormalizer
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.IrisDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview.course
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Checks which course destination and arguments a deep link resolves to.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class CourseCommunicationDeeplinkTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var navController: NavHostController

    @Before
    fun setUp() {
        navController = NavHostController(context).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
        }
        navController.graph = navController.createGraph(startDestination = "start") {
            composable("start") { }
            course(
                onNavigateToExercise = { },
                onNavigateToExerciseResultView = { },
                onNavigateToTextExerciseParticipation = { _, _ -> },
                onParticipateInQuiz = { _, _, _ -> },
                onViewQuizResults = { _, _ -> },
                onNavigateToLecture = { _, _ -> },
                onNavigateToFaq = { _, _ -> },
                onNavigateToIrisChat = { _, _, _ -> },
                onOpenIrisDestination = {},
                onOpenAiExperience = {},
                onNavigateBack = { },
                onNavigateToSearchResult = { },
                notificationSheet = { _, _ -> }
            )
        }
    }

    @Test
    fun `course communication link opens the course communication destination`() {
        open("artemis://courses/3/communication")

        assertDestination("CourseCommunicationRoute")
        assertEquals(3L, argument("courseId"))
        assertNull(argument("conversationId"))
    }

    @Test
    fun `course communication link with conversation opens the conversation in the course communication`() {
        open("artemis://courses/3/communication?conversationId=275")

        assertDestination("CourseCommunicationRoute")
        assertEquals(3L, argument("courseId"))
        assertEquals(275L, argument("conversationId"))
    }

    @Test
    fun `notification links to a conversation use the course communication link`() {
        assertEquals(
            "artemis://courses/3/communication?conversationId=275",
            CommunicationDeeplinks.ToCourseCommunication.inAppLink(3, 275)
        )
        assertEquals("artemis://courses/3/communication", CommunicationDeeplinks.ToCourseCommunication.inAppLink(3))
    }

    @Test
    fun `shared web link to a conversation opens the conversation in the course communication`() {
        open("https://artemis.tum.de/courses/3/communication?conversationId=275")

        assertDestination("CourseCommunicationRoute")
        assertEquals(3L, argument("courseId"))
        assertEquals(275L, argument("conversationId"))
    }

    @Test
    fun `shared web link to an answer opens its conversation in the course communication`() {
        open(
            "https://artemis.tum.de/courses/3/communication?conversationId=275&focusPostId=51" +
                "&openThreadOnFocus=1&messageId=51&focusReplyId=60"
        )

        assertDestination("CourseCommunicationRoute")
        assertEquals(3L, argument("courseId"))
        assertEquals(275L, argument("conversationId"))
    }

    @Test
    fun `bare web communication link opens the course communication destination`() {
        open("https://artemis.tum.de/courses/3/communication")

        assertDestination("CourseCommunicationRoute")
        assertEquals(3L, argument("courseId"))
        assertNull(argument("conversationId"))
    }

    @Test
    fun `bare messages link is rewritten to the course communication destination`() {
        open("artemis://courses/3/messages")

        assertDestination("CourseCommunicationRoute")
        assertEquals(3L, argument("courseId"))
    }

    @Test
    fun `conversation link keeps opening the conversation`() {
        open("artemis://courses/3/messages?conversationId=275")

        assertDestination("CourseScreenRoute")
        assertEquals(275L, argument("conversationId"))
        assertEquals(false, openCommunication())
    }

    @Test
    fun `user links keep opening the direct message`() {
        open("artemis://courses/3/messages?username=ga96yen")
        assertDestination("CourseScreenRoute")
        assertEquals("ga96yen", argument("username"))

        open("artemis://courses/3/messages?userId=84")
        assertDestination("CourseScreenRoute")
        assertEquals(84L, argument("userId"))
    }

    @Test
    fun `post link keeps opening the post`() {
        open("artemis://courses/3/11/51")

        assertDestination("CourseScreenRoute")
        assertEquals(11L, argument("conversationId"))
        assertEquals(51L, argument("postId"))
    }

    @Test
    fun `plain course and exercise links keep opening the course`() {
        open("artemis://courses/3")
        assertDestination("CourseScreenRoute")
        assertEquals(false, openCommunication())

        open("artemis://courses/3/exercises")
        assertDestination("CourseScreenRoute")
        assertEquals(false, openCommunication())
    }

    @Test
    fun `lecture and faq overview links open their tab of the course`() {
        open("artemis://courses/3/lectures")
        assertDestination("CourseLecturesRoute")
        assertEquals(3L, argument("courseId"))

        open("artemis://courses/3/faq")
        assertDestination("CourseFaqRoute")
        assertEquals(3L, argument("courseId"))
    }

    @Test
    fun `an Iris link opens the Iris tab of the course`() {
        open("artemis://courses/3/iris")

        assertDestination("CourseIrisRoute")
        assertEquals(3L, argument("courseId"))
        assertNull(argument("sessionId"))
    }

    @Test
    fun `the link of an Iris notification opens the chat`() {
        open(IrisDeeplinks.ToIris.inAppLink(courseId = 3, sessionId = 12))

        assertDestination("CourseIrisRoute")
        assertEquals(3L, argument("courseId"))
        assertEquals(12L, argument("sessionId"))
    }

    private fun open(link: String) {
        val uri = IncomingLinkNormalizer.normalize(Uri.parse(link))!!
        navController.navigate(uri)
    }

    private fun assertDestination(routeName: String) {
        val route = navController.currentDestination?.route.orEmpty()
        assertTrue(route.contains(routeName), "Expected $routeName but was $route")
    }

    private fun argument(name: String): Any? = navController.currentBackStackEntry?.arguments?.get(name)

    // Not part of any deep link, so it is only present in the arguments when set. Missing means the default false.
    private fun openCommunication(): Boolean =
        navController.currentBackStackEntry?.arguments?.getBoolean("openCommunication", false) ?: false
}
