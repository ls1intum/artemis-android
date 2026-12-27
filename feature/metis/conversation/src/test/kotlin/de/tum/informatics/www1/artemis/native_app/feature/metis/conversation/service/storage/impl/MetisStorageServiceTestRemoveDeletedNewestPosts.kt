package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.AnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.StandalonePostSnapshot
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class MetisStorageServiceTestRemoveDeletedNewestPosts : MetisStorageBaseTest() {

    private val author = User(id = 20, name = "AuthorName")

    private val post1 = serverPost(id = 1, epochSeconds = 100)
    private val post2 = serverPost(id = 2, epochSeconds = 200)
    private val post3 = serverPost(id = 3, epochSeconds = 300)

    private fun serverPost(id: Long, epochSeconds: Long): StandalonePost = StandalonePost(
        id = id,
        author = author,
        creationDate = Instant.fromEpochSeconds(epochSeconds),
        content = "Post $id",
        conversation = conversation
    )

    private fun clientPost(epochSeconds: Long): StandalonePost = serverPost(id = 0, epochSeconds = epochSeconds).copy(id = null)

    private suspend fun storeServerPosts(vararg posts: StandalonePost) {
        sut.insertOrUpdatePosts(token = token, host = host, metisContext = metisContext, posts = posts.toList())
    }

    private suspend fun reconcile(
        posts: List<StandalonePost>,
        firstPage: List<StandalonePost> = posts,
        deletionCandidates: List<StandalonePostSnapshot>,
        removeAllOlderPosts: Boolean = true
    ) {
        sut.insertOrUpdatePostsAndRemoveDeletedNewestPosts(
            token = token,
            host = host,
            metisContext = metisContext,
            posts = posts,
            firstPage = firstPage,
            deletionCandidates = deletionCandidates,
            removeAllOlderPosts = removeAllOlderPosts
        )
    }

    private suspend fun storedServerPostIds(): Set<Long?> =
        getStoredPosts(metisContext).map { it.serverPostId }.toSet()

    @Test
    fun `test GIVEN the newest post was deleted on the server WHEN reconciling with the first page THEN it is removed`() = runTest {
        storeServerPosts(post1, post2, post3)
        val candidates = sut.getServerSidePostSnapshots(host, metisContext)

        reconcile(posts = listOf(post2, post1), deletionCandidates = candidates)

        assertEquals(setOf<Long?>(1, 2), storedServerPostIds())
    }

    @Test
    fun `test GIVEN the first page is empty WHEN reconciling THEN all candidates are removed and pending posts are kept`() = runTest {
        storeServerPosts(post1, post2)
        sut.insertClientSidePost(token, host, metisContext, clientPost(epochSeconds = 50), "pending-client-id")
        val candidates = sut.getServerSidePostSnapshots(host, metisContext)

        reconcile(posts = emptyList(), deletionCandidates = candidates)

        val storedPosts = getStoredPosts(metisContext)
        assertEquals(listOf("pending-client-id"), storedPosts.map { it.clientPostId })
    }

    @Test
    fun `test GIVEN a missing post shares the second of the oldest first page post WHEN reconciling THEN it is kept`() = runTest {
        val sameSecondPost = serverPost(id = 4, epochSeconds = 200).copy(creationDate = Instant.fromEpochMilliseconds(200_200))
        val nextSecondPost = serverPost(id = 5, epochSeconds = 201)
        storeServerPosts(post1, sameSecondPost, nextSecondPost, post3)
        val candidates = sut.getServerSidePostSnapshots(host, metisContext)

        val oldestFirstPagePost = post2.copy(creationDate = Instant.fromEpochMilliseconds(200_700))
        reconcile(posts = listOf(post3, oldestFirstPagePost), deletionCandidates = candidates)

        assertEquals(setOf<Long?>(2, 3, 4), storedServerPostIds())
    }

    @Test
    fun `test GIVEN a websocket post arrives after the snapshot WHEN reconciling THEN it is kept`() = runTest {
        storeServerPosts(post1, post2)
        val candidates = sut.getServerSidePostSnapshots(host, metisContext)

        sut.insertLiveCreatedPost(token, host, metisContext, serverPost(id = 9, epochSeconds = 900))

        reconcile(posts = listOf(post2, post1), deletionCandidates = candidates)

        assertEquals(setOf<Long?>(1, 2, 9), storedServerPostIds())
    }

    @Test
    fun `test GIVEN pending posts and a pending answer WHEN reconciling THEN they are kept`() = runTest {
        storeServerPosts(post1, post2, post3)
        sut.insertClientSidePost(token, host, metisContext, clientPost(epochSeconds = 150), "pending-old")
        sut.insertClientSidePost(token, host, metisContext, clientPost(epochSeconds = 900), "pending-new")
        sut.insertClientSidePost(
            token,
            host,
            metisContext,
            AnswerPost(author = author, creationDate = Instant.fromEpochSeconds(950), content = "Answer", post = post2),
            "pending-answer"
        )
        val candidates = sut.getServerSidePostSnapshots(host, metisContext)

        // The parent carries a server answer: updating a post without any answers removes its pending answers, independent of this check.
        val serverAnswer = AnswerPost(id = 12, author = author, creationDate = Instant.fromEpochSeconds(250), content = "Server answer")
        reconcile(
            posts = listOf(post2.copy(answers = listOf(serverAnswer))),
            deletionCandidates = candidates,
            removeAllOlderPosts = false
        )

        val storedPosts = getStoredPosts(metisContext)
        assertEquals(setOf<Long?>(1, 2, null), storedPosts.map { it.serverPostId }.toSet())
        assertEquals(
            setOf("pending-old", "pending-new"),
            storedPosts.filter { it.serverPostId == null }.map { it.clientPostId }.toSet()
        )
        assertTrue(
            "pending-answer" in storedPosts.single { it.serverPostId == 2L }.answers.orEmpty().map { it.clientPostId }
        )
    }

    @Test
    fun `test GIVEN a stored answer WHEN taking the snapshot and reconciling THEN the answer is no candidate and kept`() = runTest {
        val answer = AnswerPost(id = 11, author = author, creationDate = Instant.fromEpochSeconds(900), content = "Answer")
        val post2WithAnswer = post2.copy(answers = listOf(answer))
        storeServerPosts(post1, post2WithAnswer)
        val candidates = sut.getServerSidePostSnapshots(host, metisContext)

        assertEquals(setOf(1L, 2L), candidates.map { it.serverPostId }.toSet())

        reconcile(posts = listOf(post2WithAnswer, post1), deletionCandidates = candidates)

        assertEquals(
            listOf<Long?>(11),
            getStoredPosts(metisContext).single { it.serverPostId == 2L }.answers.orEmpty().map { it.serverPostId }
        )
    }

    @Test
    fun `test GIVEN a later page WHEN removing deleted posts THEN only posts within the page interval are removed`() = runTest {
        val post4 = serverPost(id = 4, epochSeconds = 400)
        storeServerPosts(post1, post2, post3, post4)

        sut.insertOrUpdatePostsAndRemoveDeletedPosts(
            token = token,
            host = host,
            metisContext = metisContext,
            posts = listOf(post3, post1),
            removeAllOlderPosts = false
        )

        assertEquals(setOf<Long?>(1, 3, 4), storedServerPostIds())
    }
}
