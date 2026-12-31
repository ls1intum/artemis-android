package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.overview.ConversationSettingsScreen
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.overview.ConversationSettingsViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.serialization.DeserializationStrategy
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLooper
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationSettingsRecreationTest : BaseComposeTest() {

    private var conversationRequests = 0

    /** While set, the server does not answer requests for the conversation and its members. */
    private var pendingAnswer: CompletableDeferred<Unit>? = null

    private var conversations: NetworkResponse<List<Conversation>> = NetworkResponse.Response(listOf(channel("Old topic")))

    private val conversationService = mockk<ConversationService> {
        coEvery { getConversations(any(), any(), any()) } coAnswers {
            conversationRequests++
            pendingAnswer?.await()
            conversations
        }
        coEvery { updateConversation(any(), any(), any(), any(), any(), any(), any(), any()) } returns
                NetworkResponse.Response(true)
        coEvery { getMembers(any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            pendingAnswer?.await()
            NetworkResponse.Response(listOf(ConversationUser(id = 10, username = "alice", name = "Alice")))
        }
    }

    private val viewModel by lazy { createViewModel(SavedStateHandle()) }

    private fun createViewModel(
        savedStateHandle: SavedStateHandle,
        courseId: Long = 1,
        conversationId: Long = 2
    ): ConversationSettingsViewModel =
        ConversationSettingsViewModel(
            initialCourseId = courseId,
            initialConversationId = conversationId,
            conversationService = conversationService,
            accountService = mockk<AccountService> {
                every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("", "user"))
            },
            serverConfigurationService = mockk<ServerConfigurationService> {
                every { serverUrl } returns flowOf("https://example.com")
            },
            networkStatusProvider = mockk<NetworkStatusProvider> {
                every { currentNetworkStatus } returns flowOf(NetworkStatusProvider.NetworkStatus.Internet)
            },
            accountDataService = mockk<AccountDataService> {
                every { onArtemisContextChanged } returns
                        flowOf(ArtemisContextImpl.LoggedIn("https://example.com", "", "user"))
                coEvery { getAccountData() } returns NetworkResponse.Response(Account(id = 7, username = "user"))
            },
            websocketProvider = mockk<WebsocketProvider> {
                every {
                    subscribeMessage(any(), any<DeserializationStrategy<ConversationWebsocketDto>>())
                } returns emptyFlow()
            },
            savedStateHandle = savedStateHandle
        )

    @After
    fun tearDown() = viewModel.viewModelScope.cancel()

    @Test
    fun `the content and the unsaved changes stay when the activity is recreated`() {
        val restoration = showScreen()
        replaceText("Old topic", "New topic")

        pendingAnswer = CompletableDeferred()
        showAgain(restoration)

        composeTestRule.onNodeWithText(moreInfo).assertExists()
        composeTestRule.onNodeWithText("New topic").assertExists()
    }

    @Test
    fun `a conversation that is not among those of the user any more is not kept`() =
        assertFailureIsShownAfter(NetworkResponse.Response(emptyList()))

    @Test
    fun `a conversation the user may not access any more is not kept`() =
        assertFailureIsShownAfter(NetworkResponse.Failure(clientError(HttpStatusCode.Forbidden)))

    @Test
    fun `a conversation that does not exist any more is not kept`() =
        assertFailureIsShownAfter(NetworkResponse.Failure(clientError(HttpStatusCode.NotFound)))

    @Test
    fun `the content stays when the refresh fails for another reason`() {
        val restoration = showScreen()

        conversations = NetworkResponse.Failure(IOException("offline"))
        val requestsBefore = conversationRequests
        restoration.emulateSavedInstanceStateRestore()
        // The failure is only reported after the last of three attempts
        waitUntil { conversationRequests >= requestsBefore + 3 }
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText(moreInfo).assertExists()
    }

    @Test
    fun `a saved value gives way to the refreshed one and an unsaved one stays`() {
        val restoration = showScreen()
        replaceText("Old topic", "My topic")
        save()
        replaceText("Old description", "My description")

        val topics = mutableListOf<String>()
        val collection = viewModel.viewModelScope.launch(Dispatchers.Unconfined) { viewModel.topic.toList(topics) }
        conversations = NetworkResponse.Response(listOf(channel("Topic of another moderator")))
        val answer = CompletableDeferred<Unit>().also { pendingAnswer = it }
        showAgain(restoration)
        composeTestRule.onNodeWithText("My topic").assertExists()

        answer.complete(Unit)
        waitUntil { isShown("Topic of another moderator") }

        composeTestRule.onNodeWithText("My description").assertExists()
        assertEquals(listOf("My topic", "Topic of another moderator"), topics)
        assertTrue(viewModel.isDirty.value)
        collection.cancel()
    }

    @Test
    fun `a saved value stays when another one is saved while the refresh is running`() {
        val restoration = showScreen()
        replaceText("Old topic", "My topic")
        save()

        pendingAnswer = CompletableDeferred()
        showAgain(restoration)
        replaceText("Old description", "My description")
        save()

        composeTestRule.onNodeWithText("My topic").assertExists()
        composeTestRule.onNodeWithText("My description").assertExists()
    }

    @Test
    fun `the unsaved changes stay when the process ended and the same conversation is shown`() {
        val restored = createViewModel(savedStateWithUnsavedTopic())

        restored.updateConversation(1, 2)
        restored.refreshConversationData()
        waitUntil { restored.conversation.value is DataState.Success }

        assertEquals("Unsaved topic", restored.topic.value)
        assertTrue(restored.isDirty.value)
        restored.viewModelScope.cancel()
    }

    @Test
    fun `the unsaved changes are not taken over by another conversation after the process ended`() =
        assertUnsavedTopicIsDiscarded(courseId = 1, conversationId = 3)

    @Test
    fun `the unsaved changes are not taken over by a conversation of another course after the process ended`() =
        assertUnsavedTopicIsDiscarded(courseId = 4, conversationId = 2)

    private fun assertUnsavedTopicIsDiscarded(courseId: Long, conversationId: Long) {
        val savedState = savedStateWithUnsavedTopic()
        conversations = NetworkResponse.Response(listOf(channel("Topic of the other channel", id = conversationId)))
        val other = createViewModel(savedState, courseId, conversationId)

        // Called by the screen when it is shown
        other.updateConversation(courseId, conversationId)
        other.refreshConversationData()
        waitUntil { other.conversation.value is DataState.Success }

        assertEquals("Topic of the other channel", other.topic.value)
        assertFalse(other.isDirty.value)
        other.viewModelScope.cancel()
    }

    /** What the system restores after the process ended while conversation 2 of course 1 had an unsaved topic. */
    private fun savedStateWithUnsavedTopic(): SavedStateHandle {
        val savedState = SavedStateHandle()
        val ended = createViewModel(savedState)
        ended.updateTopic("Unsaved topic")
        ended.viewModelScope.cancel()
        return SavedStateHandle(savedState.keys().associateWith { key -> savedState.get<Any?>(key) })
    }

    private val moreInfo get() = context.getString(R.string.conversation_settings_section_more_info)

    private fun channel(topic: String, id: Long = 2) = ChannelChat(
        id = id,
        name = "general",
        topic = topic,
        description = "Old description",
        hasChannelModerationRights = true
    )

    private fun clientError(status: HttpStatusCode) = mockk<ClientRequestException>(relaxed = true) {
        every { response.status } returns status
    }

    private fun assertFailureIsShownAfter(answer: NetworkResponse<List<Conversation>>) {
        val restoration = showScreen()

        conversations = answer
        restoration.emulateSavedInstanceStateRestore()

        waitUntil { isShown(context.getString(R.string.conversation_settings_failure)) }
        composeTestRule.onNodeWithText(moreInfo).assertDoesNotExist()
    }

    private fun showScreen(): StateRestorationTester {
        val restoration = StateRestorationTester(composeTestRule)
        restoration.setContent {
            MaterialTheme {
                ConversationSettingsScreen(
                    modifier = Modifier,
                    viewModel = viewModel,
                    courseId = 1,
                    conversationId = 2,
                    onNavigateBack = {},
                    onRequestAddMembers = {},
                    onRequestViewAllMembers = {},
                    onConversationLeft = {},
                    onChannelDeleted = {},
                    onSidebarToggle = {}
                )
            }
        }
        waitUntil { isShown(moreInfo) }
        return restoration
    }

    private fun showAgain(restoration: StateRestorationTester) {
        val requestsBefore = conversationRequests
        restoration.emulateSavedInstanceStateRestore()
        waitUntil { conversationRequests > requestsBefore }
        composeTestRule.waitForIdle()
    }

    private fun save() {
        composeTestRule
            .onNodeWithText(context.getString(R.string.conversation_settings_basic_data_save))
            .performScrollTo()
            .performClick()
        waitUntil { !viewModel.isDirty.value }
    }

    private fun replaceText(old: String, new: String) {
        composeTestRule
            .onNode(hasSetTextAction() and hasText(old))
            .performScrollTo()
            .performTextReplacement(new)
        composeTestRule.waitForIdle()
    }

    private fun isShown(text: String): Boolean =
        composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    // The view model runs on the main looper, which waitUntil alone does not advance.
    private fun waitUntil(condition: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
            composeTestRule.waitForIdle()
            condition()
        }
    }
}
