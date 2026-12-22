package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.device.test.NetworkStatusProviderStub
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The conversations that a share can be picked for, by section and name, and the ones it cannot be posted in.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
class SharePickerConversationsTest {

    private val fallback = "Unnamed"

    private fun user(name: String? = "", firstName: String = "", lastName: String = "", isRequestingUser: Boolean = false) =
        ConversationUser(name = name, firstName = firstName, lastName = lastName, isRequestingUser = isRequestingUser)

    private val me = user(name = "Me", isRequestingUser = true)

    private fun names(sections: SharePickerSections) = listOf(
        sections.channels.map { it.name },
        sections.groupChats.map { it.name },
        sections.directMessages.map { it.name }
    )

    @Test
    fun `conversations are grouped by kind and sorted by name`() {
        val conversations = listOf(
            OneToOneChat(id = 1, members = listOf(me, user(name = "zoe"))),
            ChannelChat(id = 2, name = "tutorials"),
            GroupChat(id = 3, name = "Project"),
            ChannelChat(id = 4, name = "General"),
            OneToOneChat(id = 5, members = listOf(me, user(name = "Adam"))),
            GroupChat(id = 6, name = "exam prep")
        )

        val sections = sharePickerSections(conversations, query = "", fallbackName = fallback)

        assertEquals(
            listOf(listOf("General", "tutorials"), listOf("exam prep", "Project"), listOf("Adam", "zoe")),
            names(sections)
        )
    }

    @Test
    fun `announcement channels without rights and archived channels are disabled with their reason`() {
        val conversations = listOf(
            ChannelChat(id = 1, name = "announcements", isAnnouncementChannel = true),
            ChannelChat(id = 2, name = "moderated announcements", isAnnouncementChannel = true, isChannelModerator = true),
            ChannelChat(id = 3, name = "instructor announcements", isAnnouncementChannel = true, hasChannelModerationRights = true),
            ChannelChat(id = 4, name = "old", isArchived = true),
            ChannelChat(id = 5, name = "old announcements", isArchived = true, isAnnouncementChannel = true),
            ChannelChat(id = 6, name = "open"),
            GroupChat(id = 7, name = "group")
        )

        val items = sharePickerSections(conversations, query = "", fallbackName = fallback).let {
            it.channels + it.groupChats + it.directMessages
        }.associate { it.conversation.id to it.disabledReason }

        assertEquals(
            mapOf(
                1L to SharePickerConversationItem.DisabledReason.ANNOUNCEMENTS_ONLY,
                2L to null,
                3L to null,
                4L to SharePickerConversationItem.DisabledReason.ARCHIVED,
                5L to SharePickerConversationItem.DisabledReason.ARCHIVED,
                6L to null,
                7L to null
            ),
            items
        )
    }

    @Test
    fun `a conversation without a usable name gets the fallback instead of failing`() {
        val conversations = listOf(
            // No partner at all, the partner of the chat would throw.
            OneToOneChat(id = 1, members = emptyList()),
            OneToOneChat(id = 2, members = listOf(me)),
            OneToOneChat(id = 3, members = listOf(me, user(name = " "))),
            OneToOneChat(id = 4, members = listOf(me, user(name = null, firstName = "Ada", lastName = "Lovelace"))),
            GroupChat(id = 5, name = null, members = emptyList()),
            GroupChat(id = 6, name = " ", members = listOf(me, user(name = "Bob"), user(name = "Cleo"))),
            ChannelChat(id = 7, name = " ")
        )

        val sections = sharePickerSections(conversations, query = "", fallbackName = fallback)

        assertEquals(
            listOf(listOf(fallback), listOf("Bob, Cleo", fallback), listOf("Ada Lovelace", fallback, fallback, fallback)),
            names(sections)
        )
    }

    @Test
    fun `the search matches the shown name in every section`() {
        val conversations = listOf(
            ChannelChat(id = 1, name = "Lecture"),
            ChannelChat(id = 2, name = "random"),
            GroupChat(id = 3, name = "lecture notes"),
            OneToOneChat(id = 4, members = listOf(me, user(name = "Lec Turer"))),
            OneToOneChat(id = 5, members = emptyList())
        )

        assertEquals(
            listOf(listOf("Lecture"), listOf("lecture notes"), emptyList()),
            names(sharePickerSections(conversations, query = " LECTURE ", fallbackName = fallback))
        )
        assertEquals(
            listOf(emptyList(), emptyList(), listOf(fallback)),
            names(sharePickerSections(conversations, query = "unnamed", fallbackName = fallback))
        )
        assertTrue(sharePickerSections(conversations, query = "nothing", fallbackName = fallback).isEmpty)
    }

    // The loading of one course.

    private val authentication = MutableStateFlow<AccountService.AuthenticationData>(
        AccountService.AuthenticationData.LoggedIn("token", "user")
    )

    private val serverUrl = MutableStateFlow("https://artemis.example/")

    private val accountService = object : AccountService {
        override val authenticationData: Flow<AccountService.AuthenticationData> = authentication
        override suspend fun storeAccessToken(jwt: String, rememberMe: Boolean) = Unit
        override suspend fun logout() = Unit
    }

    private val serverConfigurationService = object : ServerConfigurationService {
        override val serverUrl: Flow<String> = this@SharePickerConversationsTest.serverUrl
        override suspend fun updateServerUrl(serverUrl: String) = Unit
    }

    private val conversationService = mockk<ConversationService>()

    private val viewModels = mutableListOf<SharePickerConversationsViewModel>()

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun TestScope.load(courseId: Long): SharePickerConversationsViewModel {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModel = SharePickerConversationsViewModel(
            courseId, accountService, serverConfigurationService, conversationService, NetworkStatusProviderStub()
        )
        viewModels += viewModel
        runCurrent()
        return viewModel
    }

    @Test
    fun `the conversations of the course are loaded with the signed in login`() = runTest {
        val conversations = listOf<Conversation>(ChannelChat(id = 11, name = "general"))
        coEvery { conversationService.getConversations(3, "token", "https://artemis.example/") } returns
            NetworkResponse.Response(conversations)

        val viewModel = load(3)

        assertEquals(DataState.Success(conversations), viewModel.conversations.value)
    }

    @Test
    fun `another login reloads the conversations and never shows those of the old one`() = runTest {
        val old = CompletableDeferred<NetworkResponse<List<Conversation>>>()
        val fresh = listOf<Conversation>(ChannelChat(id = 12, name = "new"))
        coEvery { conversationService.getConversations(3, "token", any()) } coAnswers { old.await() }
        coEvery { conversationService.getConversations(3, "new token", any()) } returns NetworkResponse.Response(fresh)
        val viewModel = load(3)

        authentication.value = AccountService.AuthenticationData.LoggedIn("new token", "user")
        runCurrent()
        old.complete(NetworkResponse.Response(listOf(ChannelChat(id = 11, name = "old"))))
        runCurrent()

        assertEquals(DataState.Success(fresh), viewModel.conversations.value)
    }

    @Test
    fun `a logout clears the conversations`() = runTest {
        coEvery { conversationService.getConversations(3, "token", any()) } returns
            NetworkResponse.Response(listOf(ChannelChat(id = 11, name = "general")))
        val viewModel = load(3)

        authentication.value = AccountService.AuthenticationData.NotLoggedIn
        runCurrent()

        assertIs<DataState.Loading<*>>(viewModel.conversations.value)
    }

    @Test
    fun `the late answer for a course left before does not reach the next course`() = runTest {
        // Both courses know a conversation 11.
        val first = CompletableDeferred<NetworkResponse<List<Conversation>>>()
        val second = listOf<Conversation>(ChannelChat(id = 11, name = "second course"))
        coEvery { conversationService.getConversations(1, any(), any()) } coAnswers { first.await() }
        coEvery { conversationService.getConversations(2, any(), any()) } returns NetworkResponse.Response(second)
        val firstViewModel = load(1)

        // Back to the courses, the step of the first course is gone.
        firstViewModel.viewModelScope.cancel()
        val secondViewModel = load(2)
        first.complete(NetworkResponse.Response(listOf(ChannelChat(id = 11, name = "first course"))))
        runCurrent()

        assertEquals(DataState.Success(second), secondViewModel.conversations.value)
        assertIs<DataState.Loading<*>>(firstViewModel.conversations.value)
    }

    @Test
    fun `a failed load is retried on request`() = runTest {
        val conversations = listOf<Conversation>(ChannelChat(id = 11, name = "general"))
        var calls = 0
        coEvery { conversationService.getConversations(3, any(), any()) } coAnswers {
            calls += 1
            if (calls <= 3) NetworkResponse.Failure(RuntimeException("offline")) else NetworkResponse.Response(conversations)
        }
        val viewModel = load(3)
        testScheduler.advanceUntilIdle()
        assertIs<DataState.Failure<*>>(viewModel.conversations.value)

        viewModel.onRequestReload()
        testScheduler.advanceUntilIdle()

        assertEquals(DataState.Success(conversations), viewModel.conversations.value)
    }
}
