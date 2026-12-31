package de.tum.informatics.www1.artemis.native_app.android.ui.share_picker

import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.ui.NavigationBoundaryTestApplication
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.model.CourseWithScore
import de.tum.informatics.www1.artemis.native_app.core.model.Dashboard
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.service.DashboardService
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.DashboardScreenRoute
import de.tum.informatics.www1.artemis.native_app.feature.dashboard.ui.share_picker.SharePickerCoursesViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.SharePickerConversationsViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.SharePickerRequestViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.testTagForSharePickerConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import kotlin.coroutines.Continuation
import kotlin.coroutines.intrinsics.COROUTINE_SUSPENDED

/**
 * The share picker in a navigation host like that of MainActivity: picking, Back, recreation, a share that expires
 * or whose login ends while the picker is open, and that the picked conversation opens once. SharePickerActivityTest
 * covers MainActivity itself.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class)
@Category(UnitTest::class)
class SharePickerFlowTest {

    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * The app's manifest has no plain activity for the content of the test, and Koin has to be stopped even when the
     * activity fails to start.
     */
    @get:Rule
    val rules: RuleChain = RuleChain
        .outerRule(object : ExternalResource() {
            override fun before() {
                val context = ApplicationProvider.getApplicationContext<Context>()
                shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
            }

            override fun after() {
                stopKoin()
            }
        })
        .around(composeTestRule)

    private val serverUrl = "https://artemis.example.com/"

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default), serverUrl)

    private val token: SessionToken = runBlocking { sessions.login("ge12abc") }.token

    private val shares = PendingConversationShares()

    /**
     * The conversations of course 1 wait for this answer, if it is set.
     */
    private var firstCourseAnswer: CompletableDeferred<NetworkResponse<List<Conversation>>>? = null

    private val accountService = object : AccountService {
        override val authenticationData: Flow<AccountService.AuthenticationData> =
            flowOf(AccountService.AuthenticationData.LoggedIn("ge12abc", "ge12abc"))
        override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true
        override suspend fun logout() = Unit
    }

    private val serverConfigurationService = object : ServerConfigurationService {
        override val serverUrl: Flow<String> = flowOf(this@SharePickerFlowTest.serverUrl)
        override suspend fun updateServerUrl(serverUrl: String) = Unit
    }

    private val dashboardService = object : DashboardService {
        override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()
        override suspend fun loadDashboard(): NetworkResponse<Dashboard> =
            NetworkResponse.Response(Dashboard(courses = mutableListOf(course(1, "First course"), course(3, "Third course"))))
    }

    private val networkStatusProvider = object : NetworkStatusProvider {
        override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
            flowOf(NetworkStatusProvider.NetworkStatus.Internet)
    }

    /**
     * Both courses have a conversation 11, under another name.
     */
    private val conversationService = Proxy.newProxyInstance(
        ConversationService::class.java.classLoader,
        arrayOf(ConversationService::class.java)
    ) { _, method, args ->
        when {
            method.name == "getConversations" && args?.firstOrNull() == 1L ->
                firstCourseAnswer?.let { answer -> answerLater(answer, args.last()) }
                    ?: NetworkResponse.Response(listOf(ChannelChat(id = 11, name = "first general")))

            method.name == "getConversations" && args?.firstOrNull() == 3L -> NetworkResponse.Response(
                listOf(ChannelChat(id = 11, name = "third general"), ChannelChat(id = 12, name = "news", isAnnouncementChannel = true))
            )

            else -> NetworkResponse.Failure<Any>(IllegalStateException("No server in this test"))
        }
    } as ConversationService

    private lateinit var navController: NavHostController

    /**
     * Suspends the call of the proxy until [answer] completes.
     */
    @Suppress("UNCHECKED_CAST")
    private fun answerLater(answer: CompletableDeferred<NetworkResponse<List<Conversation>>>, continuation: Any): Any {
        answer.invokeOnCompletion {
            (continuation as Continuation<Any?>).resumeWith(Result.success(answer.getCompleted()))
        }
        return COROUTINE_SUSPENDED
    }

    private val key = PendingConversationShares.Key("artemis.example.com", 3, 11)

    private val requestViewModels = mutableListOf<SharePickerRequestViewModel>()

    @Before
    fun setUp() {
        loadKoinModules(
            module {
                viewModel { params ->
                    SharePickerRequestViewModel(params[0], shares, sessions.gate, serverConfigurationService)
                        .also { requestViewModels += it }
                }
                viewModel { params ->
                    SharePickerConversationsViewModel(params[0], accountService, serverConfigurationService, conversationService, networkStatusProvider)
                }
                viewModel { SharePickerCoursesViewModel(dashboardService, accountService, serverConfigurationService, networkStatusProvider) }
            }
        )
    }

    private fun course(id: Long, title: String) = CourseWithScore(
        Course(id = id, title = title),
        CourseWithScore.TotalScores(0f, 0f, CourseWithScore.TotalScores.StudentScores(0f, 0f, 0f, 0f))
    )

    private fun addRequest(token: SessionToken = this.token): String = shares.addRequest("Shared", token)

    /**
     * The entries of the conversation screen that the navigation showed, kept across recreations.
     */
    private val openedConversations = mutableSetOf<String>()

    private val content: @Composable () -> Unit = {
        navController = rememberNavController()
        DisposableEffect(navController) {
            val listener = NavController.OnDestinationChangedListener { controller, destination, _ ->
                val entry = controller.currentBackStackEntry
                if (entry != null && destination.route?.startsWith("communication") == true) openedConversations += entry.id
            }
            navController.addOnDestinationChangedListener(listener)
            onDispose { navController.removeOnDestinationChangedListener(listener) }
        }
        NavHost(navController = navController, startDestination = DashboardScreenRoute) {
            composable<DashboardScreenRoute> { Text("Dashboard") }
            sharePicker(navController)
            composable(
                route = "communication/{courseId}?conversationId={conversationId}",
                deepLinks = CommunicationDeeplinks.ToCourseCommunication.generateLinks()
            ) { entry ->
                Text("Conversation " + entry.arguments?.getString("courseId") + " " + entry.arguments?.getString("conversationId"))
            }
        }
    }

    private fun showApp(restorationTester: StateRestorationTester? = null) {
        if (restorationTester != null) restorationTester.setContent(content) else composeTestRule.setContent(content)
    }

    private fun openPicker(requestId: String) {
        composeTestRule.runOnIdle {
            navController.navigateToSharePicker(CommunicationDeeplinks.ToSharePicker.inAppLink(requestId).toUri()) { id ->
                shares.isWaiting(id, token)
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun screens(): List<String> = navController.currentBackStack.value
        .filter { it.destination !is NavGraph }
        .map { entry ->
            when {
                entry.destination.hasRoute<DashboardScreenRoute>() -> "dashboard"
                entry.destination.hasRoute<SharePickerCourses>() -> "courses"
                entry.destination.hasRoute<SharePickerConversations>() -> "conversations"
                else -> "communication"
            }
        }

    private fun assertPickerGone() {
        composeTestRule.onAllNodesWithText("Share to").assertCountEquals(0)
    }

    @Test
    fun `picking a course and a conversation hands the share over and opens the conversation once`() {
        showApp()
        val requestId = addRequest()
        openPicker(requestId)

        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Conversation 3 11").assertIsDisplayed()
        assertEquals(listOf("dashboard", "communication"), screens())
        assertEquals(emptyList<PendingConversationShares.PendingRequest>(), shares.state.value.requests)
        assertEquals(listOf("Shared"), shares.state.value.entries[key]?.map { it.text })
    }

    @Test
    fun `the course step shows only the courses, without scores and exercises that lead elsewhere`() {
        showApp()
        openPicker(addRequest())

        composeTestRule.onNodeWithText("First course").assertIsDisplayed()
        composeTestRule.onNodeWithText("Third course").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("Score").assertCountEquals(0)
        composeTestRule.onAllNodesWithText("Next Exercise").assertCountEquals(0)
    }

    @Test
    fun `a conversation that takes no share cannot be picked`() {
        showApp()
        openPicker(addRequest())

        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(12)).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Announcements only").assertIsDisplayed()
        assertEquals(listOf("dashboard", "courses", "conversations"), screens())
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `Back on the course step closes the picker and drops the share`() {
        showApp()
        val other = addRequest()
        openPicker(addRequest())

        composeTestRule.runOnIdle { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Dashboard").assertIsDisplayed()
        assertEquals(listOf(other), shares.state.value.requests.map { it.id })
    }

    @Test
    fun `Back on the conversation step returns to the courses, a late answer of the course before is not shown`() {
        val firstAnswer = CompletableDeferred<NetworkResponse<List<Conversation>>>()
        firstCourseAnswer = firstAnswer
        showApp()
        val requestId = addRequest()
        openPicker(requestId)

        composeTestRule.onNodeWithText("First course").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeTestRule.waitForIdle()
        assertEquals(listOf("dashboard", "courses"), screens())
        assertEquals(listOf(requestId), shares.state.value.requests.map { it.id })

        composeTestRule.onNodeWithText("Third course").performClick()
        firstAnswer.complete(NetworkResponse.Response(listOf(ChannelChat(id = 11, name = "first general"))))
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("third general").assertIsDisplayed()
        composeTestRule.onAllNodesWithText("first general").assertCountEquals(0)
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("Shared"), shares.state.value.entries[key]?.map { it.text })
    }

    @Test
    fun `a recreation keeps the step and the share of the picker`() {
        val restorationTester = StateRestorationTester(composeTestRule)
        showApp(restorationTester)
        val requestId = addRequest()
        openPicker(requestId)
        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.waitForIdle()

        restorationTester.emulateSavedInstanceStateRestore()

        assertEquals(listOf("dashboard", "courses", "conversations"), screens())
        assertEquals(listOf(requestId), shares.state.value.requests.map { it.id })
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("dashboard", "communication"), screens())
    }

    @Test
    fun `a share that a newer one evicts says that it expired`() {
        showApp()
        openPicker(addRequest())

        repeat(3) { addRequest() }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("This share expired. Share it again.").assertIsDisplayed()
        composeTestRule.onNodeWithText("Third course").assertDoesNotExist()
    }

    @Test
    fun `a logout while the picker is open leaves it`() {
        showApp()
        openPicker(addRequest())
        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.waitForIdle()

        runBlocking { sessions.logout() }
        composeTestRule.waitForIdle()

        assertPickerGone()
        assertEquals(listOf("dashboard"), screens())
    }

    @Test
    fun `the picker of an unknown or foreign request leaves without a change to the queue`() {
        showApp()
        val foreign = addRequest(token.copy(generation = token.generation - 1))

        openPicker("unknown")
        assertEquals(listOf("dashboard"), screens())
        openPicker(foreign)
        assertEquals(listOf("dashboard"), screens())

        assertPickerGone()
        assertEquals(listOf(foreign), shares.state.value.requests.map { it.id })
    }

    @Test
    fun `a full conversation keeps the picker open and says so`() {
        (1..5).forEach { shares.add(key, "Share $it", token) }
        showApp()
        val requestId = addRequest()
        openPicker(requestId)

        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(
            "This conversation already holds the most shares. Open it first, or pick another one."
        ).assertIsDisplayed()
        assertEquals(listOf(requestId), shares.state.value.requests.map { it.id })
    }

    @Test
    fun `the warning of a full conversation stays with its course`() {
        (1..5).forEach { shares.add(key, "Share $it", token) }
        showApp()
        openPicker(addRequest())
        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(fullWarning).assertIsDisplayed()

        composeTestRule.runOnIdle { composeTestRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeTestRule.onNodeWithText("First course").performClick()
        composeTestRule.waitForIdle()

        // Conversation 11 of the first course is another conversation, which takes the share.
        composeTestRule.onNodeWithText("first general").assertIsDisplayed()
        composeTestRule.onAllNodesWithText(fullWarning).assertCountEquals(0)
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf("dashboard", "communication"), screens())
    }

    @Test
    fun `the course step and an expired share close the picker with a close control`() {
        showApp()
        openPicker(addRequest())

        composeTestRule.onNodeWithContentDescription("Close").assertIsDisplayed()
        composeTestRule.onAllNodesWithContentDescription("Back").assertCountEquals(0)

        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithContentDescription("Back").assertIsDisplayed()
        composeTestRule.onAllNodesWithContentDescription("Close").assertCountEquals(0)

        repeat(3) { addRequest() }
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodesWithContentDescription("Back").assertCountEquals(0)
        composeTestRule.onNodeWithContentDescription("Close").performClick()
        composeTestRule.waitForIdle()

        assertPickerGone()
        assertEquals(listOf("dashboard"), screens())
    }

    @Test
    fun `an assignment while both steps are composed opens the conversation once`() {
        showApp()
        openPicker(addRequest())

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithText("Third course").performClick()
        // The course step still fades out while the conversation step fades in.
        composeTestRule.mainClock.advanceTimeBy(200)
        composeTestRule.onNodeWithText("Third course").assertExists()
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(1, openedConversations.size)
        assertEquals(listOf("dashboard", "communication"), screens())
        assertEquals(listOf("Shared"), shares.state.value.entries[key]?.map { it.text })
    }

    @Test
    fun `a logout after the assignment and before the conversation opens leaves the picker`() {
        showApp()
        openPicker(addRequest())
        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.runOnIdle { runBlocking { sessions.logout() } }
        // The share was assigned, but no frame ran since.
        assertEquals(listOf("Shared"), shares.state.value.entries[key]?.map { it.text })
        assertEquals(0, openedConversations.size)
        composeTestRule.mainClock.autoAdvance = true
        composeTestRule.waitForIdle()

        assertEquals(0, openedConversations.size)
        assertPickerGone()
        assertEquals(listOf("dashboard"), screens())
    }

    /**
     * Recreates the stopped activity and shows the app again in the new one, which restores the navigation.
     */
    private fun recreateStopped() {
        val scenario = composeTestRule.activityRule.scenario
        scenario.recreate()
        scenario.onActivity { activity -> activity.setContent(content = content) }
        scenario.moveToState(Lifecycle.State.RESUMED)
        composeTestRule.waitForIdle()
    }

    @Test
    fun `an assignment that completes while the activity is stopped opens the conversation once after a recreation`() {
        showApp()
        openPicker(addRequest())
        composeTestRule.onNodeWithText("Third course").performClick()
        composeTestRule.waitForIdle()
        val scenario = composeTestRule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)

        scenario.onActivity { requestViewModels.single().assign(3, 11) }
        shadowOf(Looper.getMainLooper()).idle()
        // A stopped activity composes nothing, so the conversation waits for the recreated one.
        assertEquals(SharePickerRequestViewModel.State.Assigned(3, 11), requestViewModels.single().state.value)
        assertEquals(0, openedConversations.size)

        recreateStopped()

        assertEquals(1, openedConversations.size)
        assertEquals(listOf("dashboard", "communication"), screens())
        assertEquals(SharePickerRequestViewModel.State.Navigated, requestViewModels.single().state.value)

        scenario.moveToState(Lifecycle.State.CREATED)
        recreateStopped()

        assertEquals(1, openedConversations.size)
        assertEquals(listOf("dashboard", "communication"), screens())
    }

    private val fullWarning = "This conversation already holds the most shares. Open it first, or pick another one."
}
