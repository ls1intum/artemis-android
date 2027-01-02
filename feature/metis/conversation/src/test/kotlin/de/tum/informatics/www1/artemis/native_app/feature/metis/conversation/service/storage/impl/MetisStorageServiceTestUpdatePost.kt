package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.ConversationWebSocketUpdateUseCase
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisPostDTO
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.AnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class MetisStorageServiceTestUpdatePost : MetisStorageBaseTest() {

    private val answer = localAnswer.copy(id = 1)

    @Test
    fun testUpdatePostWithSameClientPostId() = runTest {
        // GIVEN: Two posts in two different conversations with the same clientPostId
        val post1 = basePost
        val post2 = basePostTwo
        sut.insertOrUpdatePosts(
            token = token,
            host = host,
            metisContext = metisContext,
            posts = listOf(post1, post2),
        )

        // WHEN: Updating post1 while the MetisContext of post2 is active
        sut.updatePost(
            token = token,
            host = host,
            metisContext = metisContextTwo,
            post = post1
        )

        // THEN: The previous call should not crash and this assertion should be reached
        assert(true)
    }

    @Test
    fun `test GIVEN a saved post and a saved answer WHEN a live update without bookmarks arrives THEN both stay saved`() = runTest {
        storePosts(post(isSaved = true, answer.copy(isSaved = true)))

        receiveLiveUpdate(post(isSaved = false, answer.copy(isSaved = false)).copy(content = "Edited content"))

        val stored = loadStoredPost()
        assertEquals("Edited content", stored.content)
        assertTrue(stored.isSaved)
        assertTrue(stored.answers.single().isSaved)
    }

    @Test
    fun `test GIVEN a saved post WHEN a live update omits the bookmark THEN it stays saved`() = runTest {
        storePosts(post(isSaved = true))

        receiveLiveUpdate(post(isSaved = null))

        assertTrue(loadStoredPost().isSaved)
    }

    // Artemis 10.10 sends the bookmarks of the user who caused the update.
    @Test
    fun `test GIVEN posts that are not saved WHEN a live update has bookmarks of another user THEN nothing is saved`() = runTest {
        storePosts(post(isSaved = false, answer))

        receiveLiveUpdate(
            post(isSaved = true, answer.copy(isSaved = true), answer.copy(id = 2, isSaved = true))
        )

        val stored = loadStoredPost()
        assertFalse(stored.isSaved)
        assertEquals(2, stored.answers.size)
        assertTrue(stored.answers.none { it.isSaved })
    }

    @Test
    fun `test GIVEN a stored post WHEN posts are loaded by REST THEN the bookmarks of the response are used`() = runTest {
        storePosts(post(isSaved = false, answer))

        storePosts(post(isSaved = true, answer.copy(isSaved = true)))
        assertTrue(loadStoredPost().isSaved)
        assertTrue(loadStoredPost().answers.single().isSaved)

        storePosts(post(isSaved = false, answer))
        assertFalse(loadStoredPost().isSaved)
        assertFalse(loadStoredPost().answers.single().isSaved)
    }

    @Test
    fun `test GIVEN a saved post WHEN the response to an edit says otherwise THEN the bookmarks of the response are used`() = runTest {
        storePosts(post(isSaved = true, answer))

        sut.updatePost(token, host, metisContext, post(isSaved = false, answer.copy(isSaved = true)))

        assertFalse(loadStoredPost().isSaved)
        assertTrue(loadStoredPost().answers.single().isSaved)
    }

    private fun post(isSaved: Boolean?, vararg answers: AnswerPost): StandalonePost =
        basePost.copy(isSaved = isSaved, answers = answers.toList())

    private suspend fun storePosts(post: StandalonePost) {
        sut.insertOrUpdatePosts(token, host, metisContext, listOf(post))
    }

    private suspend fun receiveLiveUpdate(post: StandalonePost) {
        val websocketProvider = mockk<WebsocketProvider> {
            every { subscribeMessage(any(), MetisPostDTO.serializer()) } returnsMany listOf(
                flowOf(MetisPostDTO(post, MetisCrudAction.UPDATE)),
                emptyFlow()
            )
        }

        ConversationWebSocketUpdateUseCase(websocketProvider, sut)
            .updatePosts(token, host, metisContext, clientId = 20)
    }

    private suspend fun loadStoredPost(): PostPojo = getStoredPosts(metisContext).single()
}
