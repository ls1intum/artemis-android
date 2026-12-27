package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.ReplyTextStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.StoredReplyDraft
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.MetisModificationFailure
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.StandalonePostId
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationDraftLifecycleTest {
    @Test
    fun `last typed draft is persisted when view model is immediately disposed`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.storage.pauseWrites()
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Last keystroke"))
            fixture.disposeViewModel()
            fixture.storage.resumeWrites()
            runCurrent()
            assertEquals("Last keystroke", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `retained composer reloads newer stored draft on returning to conversation`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Old draft"))
            advanceTimeBy(600)
            runCurrent()
            fixture.viewModel.updateOpenedThread(StandalonePostId.ServerSideId(42))
            runCurrent()
            fixture.storage.updateStoredReplyText(fixture.token, "artemis.example", 1, 2, null, "Updated elsewhere")
            fixture.viewModel.updateOpenedThread(null)
            runCurrent()
            assertEquals("Updated elsewhere", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `visible retained composer adopts a newer externally persisted draft`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Old draft"))
            advanceTimeBy(600)
            runCurrent()
            fixture.storage.updateStoredReplyText(fixture.token, "artemis.example", 1, 2, null, "Updated elsewhere")
            runCurrent()
            assertEquals("Updated elsewhere", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `unchanged retained draft cannot overwrite a newer stored deletion on leaving`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Old draft"))
            advanceTimeBy(600)
            runCurrent()
            fixture.storage.updateStoredReplyText(fixture.token, "artemis.example", 1, 2, null, "")
            fixture.viewModel.updateOpenedThread(StandalonePostId.ServerSideId(42))
            runCurrent()
            assertEquals("", fixture.storage.text(null))
        } finally { fixture.close() }
    }

    @Test
    fun `answer send snapshots body and parent before coroutine starts`() = runTest {
        val fixture = Fixture(this, StandalonePostId.ServerSideId(42))
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Original reply"))
            val send = fixture.viewModel.createAnswerPost()
            fixture.viewModel.updateOpenedThread(StandalonePostId.ServerSideId(43))
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Other thread draft"))
            runCurrent()
            assertNull(send.await())
            coVerify(exactly = 1) { fixture.createPost.createAnswerPost(fixture.token, 1, 2, 42, "Original reply", any(), any()) }
            assertEquals("Other thread draft", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `accepted send clears its persisted draft without relying on mounted composer`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Accepted message"))
            val send = fixture.viewModel.createPost()
            runCurrent()
            assertNull(send.await())
            assertEquals("", fixture.storage.text(null))
            assertEquals("", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `older accepted answer preserves a newer persisted revision even with identical body`() = runTest {
        for (replacement in listOf("Newer reply", "Original reply")) {
            val fixture = Fixture(this, StandalonePostId.ServerSideId(42))
            try {
                fixture.viewModel.updateInitialReplyText(TextFieldValue("Original reply"))
                val send = fixture.viewModel.createAnswerPost()
                fixture.storage.updateStoredReplyText(fixture.token, "artemis.example", 1, 2, 42, "Interim change")
                fixture.storage.updateStoredReplyText(fixture.token, "artemis.example", 1, 2, 42, replacement)
                runCurrent()
                assertNull(send.await())
                assertEquals(replacement, fixture.storage.text(42))
                assertEquals(replacement, fixture.viewModel.newMessageText.value.text)
                coVerify(exactly = 1) { fixture.createPost.createAnswerPost(fixture.token, 1, 2, 42, "Original reply", any(), any()) }
            } finally { fixture.close() }
        }
    }

    @Test
    fun `rejected send keeps the composer and the stored draft`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.isAccepting = false
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Rejected message"))
            runCurrent()
            val send = fixture.viewModel.createPost()
            runCurrent()
            assertEquals(MetisModificationFailure.CREATE_POST, send.await())
            assertEquals("Rejected message", fixture.storage.text(null))
            assertEquals("Rejected message", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `send after the session of the conversation ended is rejected and keeps the composer`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.viewModel.updateInitialReplyText(TextFieldValue("Draft of A"))
            runCurrent()
            launch { fixture.sessions.logout() }
            runCurrent()
            val send = fixture.viewModel.createPost()
            runCurrent()
            assertEquals(MetisModificationFailure.CREATE_POST, send.await())
            assertEquals("Draft of A", fixture.viewModel.newMessageText.value.text)
        } finally { fixture.close() }
    }

    @Test
    fun `swipe to reply focus request applies only to its own thread and is cleared after use`() = runTest {
        val fixture = Fixture(this)
        try {
            val postId = StandalonePostId.ServerSideId(42)
            fixture.viewModel.requestThreadReplyFocus(postId)
            fixture.viewModel.updateOpenedThread(postId)
            fixture.viewModel.updateOpenedThread(postId)
            assertEquals(postId, fixture.viewModel.threadReplyFocusPostId.value)

            fixture.viewModel.clearThreadReplyFocus()
            fixture.viewModel.updateOpenedThread(postId)
            assertNull(fixture.viewModel.threadReplyFocusPostId.value)
        } finally { fixture.close() }
    }

    @Test
    fun `unfulfilled swipe to reply focus request does not survive closing the thread`() = runTest {
        val fixture = Fixture(this)
        try {
            val postId = StandalonePostId.ServerSideId(42)
            fixture.viewModel.requestThreadReplyFocus(postId)
            fixture.viewModel.updateOpenedThread(postId)
            fixture.viewModel.updateOpenedThread(null)
            fixture.viewModel.updateOpenedThread(postId)
            assertNull(fixture.viewModel.threadReplyFocusPostId.value)
        } finally { fixture.close() }
    }

    @Test
    fun `swipe to reply focus request does not apply to another thread`() = runTest {
        val fixture = Fixture(this)
        try {
            fixture.viewModel.requestThreadReplyFocus(StandalonePostId.ServerSideId(42))
            fixture.viewModel.updateOpenedThread(StandalonePostId.ServerSideId(43))
            assertNull(fixture.viewModel.threadReplyFocusPostId.value)
        } finally { fixture.close() }
    }

    private class DraftStorage : ReplyTextStorageService {
        private val values = MutableStateFlow<Map<Long?, StoredReplyDraft>>(emptyMap())
        private var writeGate: CompletableDeferred<Unit>? = null
        fun pauseWrites() { writeGate = CompletableDeferred() }
        fun resumeWrites() { writeGate?.complete(Unit) }
        fun text(postId: Long?) = values.value[postId]?.text.orEmpty()
        override suspend fun getStoredReplyText(serverHost: String, courseId: Long, conversationId: Long, postId: Long?) = text(postId)
        override fun observeStoredReplyDraft(serverHost: String, courseId: Long, conversationId: Long, postId: Long?) =
            values.map { it[postId] ?: StoredReplyDraft("") }
        override suspend fun updateStoredReplyText(token: SessionToken, serverHost: String, courseId: Long, conversationId: Long, postId: Long?, text: String): Boolean =
            updateStoredReplyDraft(token, serverHost, courseId, conversationId, postId, StoredReplyDraft(text, UUID.randomUUID().toString()))
        override suspend fun updateStoredReplyDraft(token: SessionToken, serverHost: String, courseId: Long, conversationId: Long, postId: Long?, draft: StoredReplyDraft): Boolean {
            writeGate?.await()
            values.value = values.value + (postId to draft)
            return true
        }
        override suspend fun clearStoredReplyDraftAfterSend(token: SessionToken, serverHost: String, courseId: Long, conversationId: Long, postId: Long?, sentDraft: StoredReplyDraft): StoredReplyDraft {
            val current = values.value[postId] ?: StoredReplyDraft("")
            if (current == sentDraft) updateStoredReplyText(token, serverHost, courseId, conversationId, postId, "")
            return values.value[postId] ?: StoredReplyDraft("")
        }
    }

    private class Fixture(private val scope: TestScope, initialPostId: StandalonePostId? = null) {
        val storage = DraftStorage()
        var isAccepting = true

        // Like CreatePostServiceImpl, posts are only accepted for the current session.
        val createPost = mockk<CreatePostService>(relaxed = true) {
            coEvery { createPost(any(), any(), any(), any(), any(), any()) } answers {
                isAccepting && sessions.gate.isCurrent(firstArg())
            }
            coEvery { createAnswerPost(any(), any(), any(), any(), any(), any(), any()) } answers {
                isAccepting && sessions.gate.isCurrent(firstArg())
            }
        }
        val sessions: TestSessionGate
        val token: SessionToken
        val viewModel: ConversationViewModel
        init {
            val dispatcher = StandardTestDispatcher(scope.testScheduler)
            Dispatchers.setMain(dispatcher)
            sessions = TestSessionGate(CoroutineScope(SupervisorJob() + dispatcher))
            val login = scope.launch { sessions.login() }
            scope.runCurrent()
            check(login.isCompleted)
            token = sessions.gate.currentSnapshot()!!.token
            viewModel = ConversationViewModel(
                courseId = 1,
                conversationId = 2,
                initialPostId = initialPostId,
                websocketProvider = mockk<WebsocketProvider>(relaxed = true) {
                    every { connectionState } returns emptyFlow()
                    every { isConnected } returns flowOf(false)
                },
                metisModificationService = mockk(relaxed = true),
                metisStorageService = mockk<MetisStorageService>(relaxed = true) {
                    every { getLatestKnownPost(any(), any(), any()) } returns flowOf(null)
                },
                savedPostService = mockk(relaxed = true),
                serverConfigurationService = mockk<ServerConfigurationService> {
                    every { serverUrl } returns flowOf("https://artemis.example/")
                    every { host } returns flowOf("artemis.example")
                },
                accountService = mockk<AccountService> {
                    every { authenticationData } returns flowOf(AccountService.AuthenticationData.LoggedIn("token", "user"))
                },
                networkStatusProvider = mockk<NetworkStatusProvider> { every { currentNetworkStatus } returns emptyFlow() },
                conversationService = mockk<ConversationService>(relaxed = true) {
                    coEvery { getConversations(any(), any(), any()) } returns NetworkResponse.Response(listOf(OneToOneChat(id = 2, members = emptyList())))
                },
                replyTextStorageService = storage,
                courseService = mockk(relaxed = true) { every { onArtemisContextChanged } returns emptyFlow() },
                createPostService = createPost,
                faqRepository = mockk(relaxed = true),
                accountDataService = mockk(relaxed = true) { every { onArtemisContextChanged } returns emptyFlow() },
                metisService = mockk(relaxed = true) {
                    coEvery { getPosts(any(), any(), any(), any(), any()) } returns NetworkResponse.Response(emptyList())
                },
                sessionGate = sessions.gate,
                pendingConversationShares = PendingConversationShares(),
                applicationContext = RuntimeEnvironment.getApplication(),
                coroutineContext = dispatcher
            )
            scope.runCurrent()
        }
        fun disposeViewModel() {
            viewModel.forwardMessageUseCase.viewModelScope.cancel()
            viewModel.viewModelScope.cancel()
        }
        fun close() { disposeViewModel(); Dispatchers.resetMain() }
    }
}
