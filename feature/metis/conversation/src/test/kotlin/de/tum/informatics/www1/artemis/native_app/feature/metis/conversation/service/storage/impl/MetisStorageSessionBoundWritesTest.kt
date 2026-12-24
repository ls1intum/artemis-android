package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl

import androidx.paging.ExperimentalPagingApi
import androidx.paging.LoadType
import androidx.paging.PagingConfig
import androidx.paging.PagingState
import androidx.paging.RemoteMediator
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.chatlist.MetisRemoteMediator
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Responses that arrive after their session ended must not be stored, also not for a newer session.
 */
@OptIn(ExperimentalPagingApi::class)
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class MetisStorageSessionBoundWritesTest : MetisStorageBaseTest() {

    @Test
    fun `test GIVEN a page request of session A is in flight WHEN A ends and B begins before the response arrives THEN the late page is not stored`() = runTest {
        val sessionA = sessions.gate.currentSnapshot()!!
        val response = CompletableDeferred<NetworkResponse<List<StandalonePost>>>()
        val metisService = mockk<MetisService> {
            coEvery { getPosts(any(), any(), any(), any(), any()) } coAnswers { response.await() }
        }
        val mediator = MetisRemoteMediator(
            context = metisContext,
            metisService = metisService,
            metisStorageService = sut,
            session = sessionA,
            serverUrl = sessions.serverUrl,
            host = host
        )

        val load = async {
            mediator.load(
                LoadType.APPEND,
                PagingState<Int, PostPojo>(emptyList(), null, PagingConfig(pageSize = 20), 0)
            )
        }
        testScheduler.runCurrent()

        sessions.logout()
        val sessionB = sessions.login("other")
        assertNotEquals(sessionA.token, sessionB.token)

        response.complete(NetworkResponse.Response(listOf(basePost)))
        val result = load.await()

        assertTrue(result is RemoteMediator.MediatorResult.Success)
        assertTrue((result as RemoteMediator.MediatorResult.Success).endOfPaginationReached)
        assertEquals(0, getStoredPosts(metisContext).size)
    }

    @Test
    fun `test GIVEN the thread post of session A was loaded WHEN it is stored after A ended THEN it is rejected and nothing is stored`() = runTest {
        val tokenA = token
        sessions.logout()
        sessions.login("other")

        val stored = sut.insertOrUpdatePostAndLoad(tokenA, host, metisContext, basePost)

        assertNull(stored)
        assertEquals(0, getStoredPosts(metisContext).size)
    }

    @Test
    fun `test GIVEN the current session WHEN the thread post is stored THEN it is read back in the same call`() = runTest {
        val stored = sut.insertOrUpdatePostAndLoad(token, host, metisContext, basePost)

        assertEquals(basePost.content, stored?.content)
        assertEquals(1, getStoredPosts(metisContext).size)
    }

    @Test
    fun `test GIVEN session A ended WHEN any write of A arrives THEN it is rejected`() = runTest {
        val tokenA = token
        sessions.logout()

        assertFalse(sut.insertOrUpdatePosts(tokenA, host, metisContext, listOf(basePost)))
        assertFalse(sut.insertOrUpdatePostsAndRemoveDeletedPosts(tokenA, host, metisContext, listOf(basePost), true))
        assertNull(sut.insertLiveCreatedPost(tokenA, host, metisContext, basePost))
        assertFalse(sut.updatePost(tokenA, host, metisContext, basePost))
        assertFalse(sut.deletePosts(tokenA, host, listOf(0L)))
        assertFalse(sut.insertClientSidePost(tokenA, host, metisContext, basePost, "client-id"))
        assertFalse(sut.upgradeClientSidePost(tokenA, host, metisContext, "client-id", basePost))
        assertFalse(sut.upgradeClientSideAnswerPost(tokenA, host, metisContext, "client-id", localAnswer))
        assertEquals(0, getStoredPosts(metisContext).size)
    }
}
