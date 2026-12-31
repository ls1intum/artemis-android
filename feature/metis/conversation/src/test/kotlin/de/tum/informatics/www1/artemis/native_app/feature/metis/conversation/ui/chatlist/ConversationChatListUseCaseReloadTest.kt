package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl.MetisStorageBaseTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.DataStatus
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Runs the soft reload of [ConversationChatListUseCase] against a real database and a fake server.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationChatListUseCaseReloadTest : MetisStorageBaseTest() {

    private val author = User(id = 20, name = "AuthorName")

    // The posts on the server, newest first.
    private val serverPosts = mutableListOf<StandalonePost>()

    private val requestedPages = mutableListOf<Int>()

    private var onFirstPageServed: () -> Unit = {}

    private val metisService = mockk<MetisService> {
        coEvery { getPosts(any(), any(), any(), any(), any()) } answers {
            val pageSize = secondArg<Int>()
            val pageNum = thirdArg<Int>()
            requestedPages += pageNum

            val page = serverPosts.drop(pageNum * pageSize).take(pageSize)
            if (pageNum == 0) {
                val callback = onFirstPageServed
                onFirstPageServed = {}
                callback()
            }

            NetworkResponse.Response(page)
        }
    }

    private val conversationService = mockk<ConversationService> {
        coEvery { markConversationAsRead(any(), any(), any(), any()) } returns NetworkResponse.Response(true)
    }

    private fun serverPost(id: Long, epochSeconds: Long): StandalonePost = StandalonePost(
        id = id,
        author = author,
        creationDate = Instant.fromEpochSeconds(epochSeconds),
        content = "Post $id",
        conversation = conversation
    )

    private suspend fun storeServerPosts(vararg posts: StandalonePost) {
        sut.insertOrUpdatePosts(token = token, host = host, metisContext = metisContext, posts = posts.toList())
    }

    private suspend fun TestScope.performSoftReload(expectedStatus: DataStatus = DataStatus.UpToDate) {
        startSoftReload(backgroundScope).dataStatus.first { it == expectedStatus }
        runCurrent()
    }

    private fun startSoftReload(viewModelScope: CoroutineScope): ConversationChatListUseCase {
        val testHost = host
        return ConversationChatListUseCase(
            viewModelScope = viewModelScope,
            metisService = metisService,
            conversationService = conversationService,
            metisStorageService = sut,
            metisContext = metisContext,
            onRequestSoftReload = flowOf(Unit),
            serverConfigurationService = mockk<ServerConfigurationService> {
                every { serverUrl } returns flowOf("https://artemis.example/")
                every { host } returns flowOf(testHost)
            },
            sessionGate = sessions.gate,
            conversation = MutableStateFlow<DataState<Conversation>>(DataState.Success(conversation)),
            courseId = metisContext.courseId
        )
    }

    @Test
    fun `test GIVEN the newest post was deleted while offline WHEN reloading THEN it is removed`() = runTest {
        val post1 = serverPost(id = 1, epochSeconds = 100)
        val post2 = serverPost(id = 2, epochSeconds = 200)
        storeServerPosts(post1, post2)
        serverPosts += post1

        performSoftReload()

        assertEquals(listOf<Long?>(1), getStoredPosts(metisContext).map { it.serverPostId })
    }

    @Test
    fun `test GIVEN a new post is deleted between the first and second page WHEN reloading THEN the cached posts are kept`() = runTest {
        val post1 = serverPost(id = 1, epochSeconds = 100)
        val post2 = serverPost(id = 2, epochSeconds = 200)
        val post3 = serverPost(id = 3, epochSeconds = 300)
        storeServerPosts(post1, post2, post3)
        val post3ClientId = getStoredPosts(metisContext).single { it.serverPostId == 3L }.clientPostId

        // A full first page of new posts, so that the second page has to be requested to find a known post.
        val newPosts = (1L..20L).map { serverPost(id = 100 + it, epochSeconds = 1000 + it) }
        serverPosts += newPosts.reversed()
        serverPosts += listOf(post3, post2, post1)
        onFirstPageServed = { serverPosts.removeAt(0) }

        performSoftReload()

        assertTrue(1 in requestedPages)
        val storedPost3 = getStoredPosts(metisContext).singleOrNull { it.serverPostId == 3L }
        assertEquals(post3ClientId, storedPost3?.clientPostId)
    }

    @Test
    fun `test GIVEN several pages WHEN reloading THEN the conversation is marked as read once`() = runTest {
        storeServerPosts(serverPost(id = 1, epochSeconds = 100))
        serverPosts += (1L..50L).map { serverPost(id = it, epochSeconds = 100 * it) }.reversed()

        performSoftReload()

        assertTrue(1 in requestedPages && 2 in requestedPages)
        coVerify(exactly = 1) {
            conversationService.markConversationAsRead(
                metisContext.courseId,
                metisContext.conversationId,
                any(),
                "https://artemis.example/"
            )
        }
    }

    @Test
    fun `test GIVEN marking as read fails WHEN reloading THEN the posts are still up to date`() = runTest {
        coEvery { conversationService.markConversationAsRead(any(), any(), any(), any()) } returns
                NetworkResponse.Failure(RuntimeException("offline"))
        serverPosts += serverPost(id = 1, epochSeconds = 100)

        performSoftReload()

        coVerify(exactly = 1) { conversationService.markConversationAsRead(any(), any(), any(), any()) }
        assertEquals(listOf<Long?>(1), getStoredPosts(metisContext).map { it.serverPostId })
    }

    @Test
    fun `test GIVEN the visible posts are still refreshing WHEN closing the conversation THEN it is marked as read`() = runTest {
        var requests = 0
        coEvery { metisService.getPosts(any(), any(), any(), any(), any()) } coAnswers {
            // The first request loads the new posts, the next one refreshes the visible posts.
            if (++requests > 1) awaitCancellation()
            NetworkResponse.Response(listOf(serverPost(id = 1, epochSeconds = 100)))
        }
        val requestStarted = CompletableDeferred<Unit>()
        val serverResponse = CompletableDeferred<Unit>()
        val requestFinished = CompletableDeferred<Unit>()
        coEvery { conversationService.markConversationAsRead(any(), any(), any(), any()) } coAnswers {
            requestStarted.complete(Unit)
            serverResponse.await()
            requestFinished.complete(Unit)
            NetworkResponse.Response(true)
        }
        val viewModelScope = backgroundScope + Job()

        startSoftReload(viewModelScope)
        requestStarted.await()
        viewModelScope.cancel()
        runCurrent()
        serverResponse.complete(Unit)
        runCurrent()

        assertTrue(requestFinished.isCompleted)
    }

    @Test
    fun `test GIVEN marking as read takes long WHEN reloading THEN the status does not wait for it`() = runTest {
        val serverResponse = CompletableDeferred<NetworkResponse<Boolean>>()
        coEvery { conversationService.markConversationAsRead(any(), any(), any(), any()) } coAnswers { serverResponse.await() }
        serverPosts += serverPost(id = 1, epochSeconds = 100)

        performSoftReload()

        coVerify(exactly = 1) { conversationService.markConversationAsRead(any(), any(), any(), any()) }
        serverResponse.complete(NetworkResponse.Response(true))
    }

    @Test
    fun `test GIVEN the posts cannot be loaded WHEN reloading THEN the conversation is not marked as read`() = runTest {
        coEvery { metisService.getPosts(any(), any(), any(), any(), any()) } returns
                NetworkResponse.Failure(RuntimeException("offline"))

        performSoftReload(expectedStatus = DataStatus.Outdated)

        coVerify(exactly = 0) { conversationService.markConversationAsRead(any(), any(), any(), any()) }
    }
}
