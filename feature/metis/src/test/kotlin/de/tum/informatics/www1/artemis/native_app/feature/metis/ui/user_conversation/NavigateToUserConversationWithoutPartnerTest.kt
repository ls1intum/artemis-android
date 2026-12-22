package de.tum.informatics.www1.artemis.native_app.feature.metis.ui.user_conversation

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.test.AccountDataServiceStub
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.UserIdentifier
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * One-to-one chats without a known partner must neither crash the lookup nor be mistaken for the
 * chat with the requested user.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class NavigateToUserConversationWithoutPartnerTest {

    private val clientId = 20L

    private val partnerId = 1234L

    private val createdConversationId = 99L

    private val requestingUser = ConversationUser(id = clientId, name = "Current user", isRequestingUser = true)

    private val partner = ConversationUser(id = partnerId, name = "Other user")

    private val chatWithoutMembers = OneToOneChat(id = 5)

    private val chatWithOnlyRequestingUser = OneToOneChat(id = 6, members = listOf(requestingUser))

    private val chatWithPartner = OneToOneChat(id = 7, members = listOf(requestingUser, partner))

    private var viewModel: NavigateToUserConversationViewModel? = null

    @After
    fun tearDown() {
        viewModel?.viewModelScope?.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun `chats without a partner are skipped and the chat with the partner is found`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val conversationService = conversationService(
            listOf(chatWithoutMembers, chatWithOnlyRequestingUser, chatWithPartner)
        )
        val viewModel = createViewModel(conversationService)

        advanceUntilIdle()

        assertEquals(DataState.Success<Long?>(chatWithPartner.id), viewModel.conversationId.value)
        coVerify(exactly = 0) {
            conversationService.createOneToOneConversation(any(), any<UserIdentifier>(), any(), any())
        }
    }

    @Test
    fun `only chats without a partner lead to creating the chat with the partner`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val conversationService = conversationService(
            listOf(chatWithoutMembers, chatWithOnlyRequestingUser)
        )
        val viewModel = createViewModel(conversationService)

        advanceUntilIdle()

        assertEquals(DataState.Success<Long?>(createdConversationId), viewModel.conversationId.value)
        coVerify(exactly = 1) {
            conversationService.createOneToOneConversation(
                any(),
                UserIdentifier.UserId(partnerId),
                any(),
                any()
            )
        }
    }

    private fun conversationService(existingConversations: List<Conversation>): ConversationService =
        mockk {
            coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Response(existingConversations)
            coEvery {
                createOneToOneConversation(any(), any<UserIdentifier>(), any(), any())
            } returns NetworkResponse.Response(OneToOneChat(id = createdConversationId))
        }

    private fun createViewModel(conversationService: ConversationService): NavigateToUserConversationViewModel {
        val created = NavigateToUserConversationViewModel(
            courseId = 1,
            userIdentifier = UserIdentifier.UserId(partnerId),
            serverConfigurationService = mockk<ServerConfigurationService> {
                every { serverUrl } returns flowOf("https://artemis.example/")
            },
            accountService = mockk<AccountService> {
                every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("token", "user"))
            },
            conversationService = conversationService,
            accountDataService = AccountDataServiceStub(Account(id = clientId)),
            networkStatusProvider = NetworkStatusProviderStub()
        )
        viewModel = created
        return created
    }
}
