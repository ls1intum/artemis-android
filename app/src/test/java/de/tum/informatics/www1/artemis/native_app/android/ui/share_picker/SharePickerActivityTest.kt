package de.tum.informatics.www1.artemis.native_app.android.ui.share_picker

import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.android.appModule
import de.tum.informatics.www1.artemis.native_app.android.ui.MainActivity
import de.tum.informatics.www1.artemis.native_app.android.ui.NavigationBoundaryTestApplication
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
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
import de.tum.informatics.www1.artemis.native_app.feature.login.service.ServerNotificationStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker.testTagForSharePickerConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.koin.core.context.GlobalContext
import org.koin.core.context.loadKoinModules
import org.koin.core.context.stopKoin
import org.koin.dsl.bind
import org.koin.dsl.module
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

/**
 * A share to the app itself through MainActivity: the picker on a cold and a warm start, after a recreation and after
 * the end of the process, and for picker links that another app launches.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = NavigationBoundaryTestApplication::class, sdk = [34])
@Category(UnitTest::class)
class SharePickerActivityTest {

    @get:Rule
    val composeTestRule = createEmptyComposeRule()

    private val serverUrl = "https://artemis.invalid/"

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default), serverUrl)

    private val token: SessionToken = runBlocking { sessions.login("ge12abc") }.token

    private val endedToken = token.copy(generation = token.generation - 1)

    private val courseTitle = "Course Three"

    private val channelName = "general"

    private val key = PendingConversationShares.Key("artemis.invalid", 3, 11)

    private val testModule = module {
        single<Application> { ApplicationProvider.getApplicationContext() } bind Context::class
        single<SessionGate> { sessions.gate }
        // Otherwise the app starts with the notification setup.
        single<ServerNotificationStorageService> {
            object : ServerNotificationStorageService {
                override suspend fun hasDisplayedForServer(serverUrl: String): Boolean = true
                override suspend fun setHasDisplayed(serverUrl: String) = Unit
            }
        }
        single<AccountService> {
            object : AccountService {
                override val authenticationData: Flow<AccountService.AuthenticationData> =
                    flowOf(AccountService.AuthenticationData.LoggedIn("ge12abc", "ge12abc"))
                override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = true
                override suspend fun logout() = Unit
            }
        }
        single<ServerConfigurationService> {
            object : ServerConfigurationService {
                override val serverUrl: Flow<String> = MutableStateFlow(this@SharePickerActivityTest.serverUrl)
                override suspend fun updateServerUrl(serverUrl: String) = Unit
            }
        }
        single<DashboardService> {
            object : DashboardService {
                override val onArtemisContextChanged: Flow<ArtemisContext.LoggedIn> = emptyFlow()
                override suspend fun loadDashboard(): NetworkResponse<Dashboard> = NetworkResponse.Response(
                    Dashboard(courses = mutableListOf(course()))
                )
            }
        }
        single<ConversationService> { conversationService() }
        single<NetworkStatusProvider> {
            object : NetworkStatusProvider {
                override val currentNetworkStatus: Flow<NetworkStatusProvider.NetworkStatus> =
                    flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            }
        }
    }

    private val shares: PendingConversationShares get() = GlobalContext.get().get()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        loadKoinModules(listOf(appModule, testModule))
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    private fun course() = CourseWithScore(
        Course(id = 3, title = courseTitle),
        CourseWithScore.TotalScores(0f, 0f, CourseWithScore.TotalScores.StudentScores(0f, 0f, 0f, 0f))
    )

    /**
     * Only the conversations of course 3 are needed, everything else fails like a server that cannot be reached.
     */
    private fun conversationService(): ConversationService = Proxy.newProxyInstance(
        ConversationService::class.java.classLoader,
        arrayOf(ConversationService::class.java)
    ) { _, method, args ->
        when {
            method.name == "getConversations" && args?.firstOrNull() == 3L ->
                NetworkResponse.Response(listOf(ChannelChat(id = 11, name = channelName)))

            else -> NetworkResponse.Failure<Any>(IllegalStateException("No server in this test"))
        }
    } as ConversationService

    private fun shareWithoutShortcut(text: String = "Shared"): Intent = Intent(Intent.ACTION_SEND)
        .setClass(context, MainActivity::class.java)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, text)

    private fun pickerLink(requestId: String): Intent =
        Intent(Intent.ACTION_VIEW, CommunicationDeeplinks.ToSharePicker.inAppLink(requestId).toUri())
            .setClass(context, MainActivity::class.java)

    private fun launcher(): Intent = Intent(Intent.ACTION_MAIN).setClass(context, MainActivity::class.java)

    private fun launch(intent: Intent): ActivityController<MainActivity> {
        val controller = Robolectric.buildActivity(MainActivity::class.java, intent).setup()
        composeTestRule.waitForIdle()
        return controller
    }

    private fun assertPickerShown() {
        composeTestRule.onNodeWithText("Share to").assertIsDisplayed()
        composeTestRule.onNodeWithText(courseTitle).assertIsDisplayed()
    }

    private fun assertPickerGone() {
        composeTestRule.onAllNodesWithText("Share to").assertCountEquals(0)
    }

    private fun requestIds(): List<String> = shares.state.value.requests.map { it.id }

    @Test
    fun `a share on a cold start opens the picker and hands the share to the picked conversation`() {
        launch(shareWithoutShortcut())
        assertPickerShown()
        assertEquals(1, requestIds().size)

        composeTestRule.onNodeWithText(courseTitle).performClick()
        composeTestRule.onNodeWithTag(testTagForSharePickerConversation(11)).performClick()
        composeTestRule.waitForIdle()

        assertPickerGone()
        assertEquals(emptyList<String>(), requestIds())
        assertEquals(listOf("Shared"), shares.state.value.entries[key]?.map { it.text })
    }

    @Test
    fun `a share while the app runs opens the picker`() {
        val controller = launch(launcher())
        assertPickerGone()

        controller.newIntent(shareWithoutShortcut())
        composeTestRule.waitForIdle()

        assertPickerShown()
        assertEquals(1, requestIds().size)
    }

    @Test
    fun `a recreation keeps the picker and adds no second request`() {
        val controller = launch(shareWithoutShortcut())
        val requests = shares.state.value.requests

        controller.recreate()
        composeTestRule.waitForIdle()

        assertPickerShown()
        assertEquals(requests, shares.state.value.requests)
    }

    @Test
    fun `a restored picker whose request ended with the process leaves to the dashboard`() {
        val intent = shareWithoutShortcut()
        val controller = launch(intent)
        val savedState = Bundle()
        controller.saveInstanceState(savedState).pause().stop().destroy()
        // The new process starts with an empty queue.
        shares.clear()

        // The system restores the activity with the share that started it.
        Robolectric.buildActivity(MainActivity::class.java, intent).setup(savedState)
        composeTestRule.waitForIdle()

        assertPickerGone()
        assertEquals(emptyList<String>(), requestIds())
    }

    @Test
    fun `a picker link of another app to a waiting request shows its picker and assigns nothing`() {
        val requestId = shares.addRequest("Shared", token)

        launch(pickerLink(requestId))

        assertPickerShown()
        assertEquals(listOf(requestId), requestIds())
        assertEquals(emptyMap<PendingConversationShares.Key, List<PendingConversationShares.Entry>>(), shares.state.value.entries)
    }

    @Test
    fun `a picker link of another app to an unknown request opens nothing`() {
        val controller = launch(pickerLink("b9a8c2b4-0000-4000-8000-000000000000"))
        assertPickerGone()

        controller.newIntent(pickerLink("unknown"))
        composeTestRule.waitForIdle()

        assertPickerGone()
        assertEquals(emptyList<String>(), requestIds())
    }

    @Test
    fun `a picker link of another app to a request of another login leaves and keeps the request`() {
        val requestId = shares.addRequest("Shared", endedToken)

        val controller = launch(pickerLink(requestId))
        assertPickerGone()
        controller.newIntent(pickerLink(requestId))
        composeTestRule.waitForIdle()

        assertPickerGone()
        assertEquals(listOf(requestId), requestIds())
    }

    @Test
    fun `the picker link of the open picker while the app runs adds no second picker`() {
        val controller = launch(shareWithoutShortcut())
        val requestId = requestIds().single()

        controller.newIntent(pickerLink(requestId))
        composeTestRule.waitForIdle()
        assertPickerShown()

        // A single Back on the course step closes the only picker and drops the share.
        controller.get().onBackPressedDispatcher.onBackPressed()
        composeTestRule.waitForIdle()
        assertPickerGone()
        assertEquals(emptyList<String>(), requestIds())
    }

    @Test
    fun `a picker link that opens no picker while the app runs leaves the open picker as it is`() {
        val controller = launch(shareWithoutShortcut())
        val requestId = requestIds().single()
        val foreign = shares.addRequest("Foreign", endedToken)

        listOf(
            Intent(Intent.ACTION_VIEW, "artemis://share-picker".toUri()).setClass(context, MainActivity::class.java),
            pickerLink("unknown"),
            pickerLink(foreign)
        ).forEach { link ->
            controller.newIntent(link)
            composeTestRule.waitForIdle()
            assertPickerShown()
        }
        assertEquals(listOf(requestId, foreign), requestIds())

        // The picker is still that of the share, a single Back closes it and drops the share.
        controller.get().onBackPressedDispatcher.onBackPressed()
        composeTestRule.waitForIdle()
        assertPickerGone()
        assertEquals(listOf(foreign), requestIds())
    }

    @Test
    fun `the picker link of another waiting request while the app runs replaces the open picker`() {
        val controller = launch(shareWithoutShortcut())
        val first = requestIds().single()
        val second = shares.addRequest("Second", token)

        controller.newIntent(pickerLink(second))
        composeTestRule.waitForIdle()
        assertPickerShown()

        controller.get().onBackPressedDispatcher.onBackPressed()
        composeTestRule.waitForIdle()
        assertPickerGone()
        assertEquals(listOf(first), requestIds())
    }
}
