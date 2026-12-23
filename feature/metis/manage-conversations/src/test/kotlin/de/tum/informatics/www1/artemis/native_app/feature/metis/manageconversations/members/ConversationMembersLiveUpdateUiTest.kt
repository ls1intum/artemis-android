package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.members

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextImpl
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.test.BaseComposeTest
import de.tum.informatics.www1.artemis.native_app.core.ui.common.top_app_bar.CollapsingContentState
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.members.ConversationMembersBody
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.members.ConversationMembersViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.members.testTagForMember
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.DeserializationStrategy
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationMembersLiveUpdateUiTest : BaseComposeTest() {

    private var serverMembers = listOf(ConversationUser(id = 10, username = "alice", name = "Alice"))
    private var getMembersCalls = 0

    /** While set, the server does not answer requests for the conversation and its members. */
    private var pendingAnswer: CompletableDeferred<Unit>? = null

    private val conversationUpdates = MutableSharedFlow<ConversationWebsocketDto>(extraBufferCapacity = 1)

    private val conversationService = mockk<ConversationService> {
        coEvery { getConversations(any(), any(), any()) } coAnswers {
            pendingAnswer?.await()
            NetworkResponse.Response(listOf(ChannelChat(id = 2, name = "general")))
        }
        coEvery { getMembers(any(), any(), any(), any(), any(), any(), any()) } coAnswers {
            getMembersCalls++
            pendingAnswer?.await()
            NetworkResponse.Response(if (arg<Int>(4) == 0) serverMembers else emptyList())
        }
    }

    private val viewModel by lazy {
        ConversationMembersViewModel(
            initialCourseId = 1,
            initialConversationId = 2,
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
                } returns conversationUpdates
            },
            savedStateHandle = SavedStateHandle()
        )
    }

    @Test
    fun `the members stay visible while they are loaded again after an update`() {
        composeTestRule.setContent {
            MaterialTheme {
                ConversationMembersBody(
                    modifier = Modifier,
                    courseId = 1,
                    conversationId = 2,
                    query = "",
                    collapsingContentState = CollapsingContentState(),
                    viewModel = viewModel
                )
            }
        }
        waitUntil { isMemberShown("alice") && conversationUpdates.subscriptionCount.value > 0 }

        val answer = CompletableDeferred<Unit>().also { pendingAnswer = it }
        val callsBefore = getMembersCalls
        serverMembers = serverMembers + ConversationUser(id = 11, username = "bob", name = "Bob")
        assertTrue(
            conversationUpdates.tryEmit(ConversationWebsocketDto(ChannelChat(id = 2, name = "general"), MetisCrudAction.UPDATE))
        )
        waitUntil { getMembersCalls > callsBefore }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(testTagForMember("alice")).assertExists()

        answer.complete(Unit)
        waitUntil { isMemberShown("bob") }
        composeTestRule.onNodeWithTag(testTagForMember("alice")).assertExists()

        viewModel.viewModelScope.cancel()
    }

    private fun isMemberShown(username: String): Boolean =
        composeTestRule.onAllNodesWithTag(testTagForMember(username)).fetchSemanticsNodes().isNotEmpty()

    // The view model runs on the main looper, which waitUntil alone does not advance.
    private fun waitUntil(condition: () -> Boolean) {
        composeTestRule.waitUntil(timeoutMillis = 10_000) {
            composeTestRule.waitForIdle()
            condition()
        }
    }
}
