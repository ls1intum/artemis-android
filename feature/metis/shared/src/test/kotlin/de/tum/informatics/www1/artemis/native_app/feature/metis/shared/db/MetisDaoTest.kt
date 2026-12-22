package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db

import android.annotation.SuppressLint
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.testing.asSnapshot
import androidx.test.platform.app.InstrumentationRegistry
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.UserRole
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.AnswerPostingEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.BasePostingEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.MetisPostContextEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.MetisUserEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.PostReactionEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.StandalonePostingEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metistest.MetisDatabaseProviderMock
import de.tum.informatics.www1.artemis.native_app.feature.metistest.MetisTestDatabase
import de.tum.informatics.www1.artemis.native_app.feature.metistest.loadAsList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class MetisDaoTest {

    private val serverId = "host"
    private val courseId = 1L
    private val conversationId = 1L
    private val clientPostId = "clientPostId"

    private val user = MetisUserEntity(
        serverId = serverId,
        id = 4,
        displayName = "User4",
        imageUrl = null,
    )
    private val basePost = BasePostingEntity(
        postId = clientPostId,
        serverId = serverId,
        postingType = BasePostingEntity.PostingType.STANDALONE,
        authorId = user.id,
        creationDate = Clock.System.now(),
        updatedDate = Clock.System.now(),
        content = "post content",
        authorRole = UserRole.USER,
        hasForwardedMessages = false,
        isSaved = false,
    )
    private val metisContext = MetisPostContextEntity(
        serverId = serverId,
        courseId = courseId,
        conversationId = conversationId,
        serverPostId = 1,
        clientPostId = clientPostId,
        postingType = BasePostingEntity.PostingType.STANDALONE,
    )
    private val post = StandalonePostingEntity(
        postId = clientPostId,
        title = null,
        context = null,
        displayPriority = BasePostingEntity.DisplayPriority.NONE,
        resolved = false,
        liveCreated = false
    )
    private val reaction = PostReactionEntity(
        postId = clientPostId,
        authorId = user.id,
        serverId = serverId,
        emojiId = "emojiId",
        id = 1,
    )

    private lateinit var database: MetisTestDatabase
    private lateinit var metisDao: MetisDao

    @Before
    fun setup() {
        val databaseProviderMock = MetisDatabaseProviderMock(InstrumentationRegistry.getInstrumentation().context)
        database = databaseProviderMock.database
        metisDao = database.metisDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun testAddPost() = runBlocking {
        // GIVEN: A inserted post
        insertStandalonePost()

        // WHEN: Querying the post
        val storedPosts = metisDao.queryCoursePosts(
            courseId = courseId,
            conversationId = conversationId,
            serverId = serverId,
        ).loadAsList()

        // THEN: Return post with correct userId and clientPostId
        assertEquals(1, storedPosts.size)
        val storedPost = storedPosts[0]
        assertEquals(user.id, storedPost.authorId)
        assertEquals(clientPostId, storedPost.clientPostId)
    }

    @Test
    fun testDeletePost() = runBlocking {
        // GIVEN: A inserted post
        insertStandalonePost()

        // WHEN: Deleting the post
        metisDao.deletePostingWithClientSideId(clientPostId)

        // THEN: The post is deleted in both tables
        database.query("SELECT * FROM standalone_postings", args = null).use {
            assertEquals(0, it.count)
        }
        database.query("SELECT * FROM postings", args = null).use {
            assertEquals(0, it.count)
        }

        // AND: The post context is deleted
        database.query("SELECT * FROM metis_post_context", args = null).use {
            assertEquals(0, it.count)
        }
    }

    @Test
    fun testAddPostWithReaction() = runBlocking {
        // GIVEN: A inserted post with a reaction
        insertStandalonePost()
        metisDao.insertReactions(listOf(reaction))

        // WHEN: Querying the post
        val storedPost = metisDao.queryCoursePosts(
            courseId = courseId,
            conversationId = conversationId,
            serverId = serverId,
        ).loadAsList()[0]

        // THEN: The reaction is stored
        assertEquals(1, storedPost.reactions.size)
        assertEquals(reaction.emojiId, storedPost.reactions[0].emojiId)
    }

    @Test
    fun testDeletePostWithReaction() = runBlocking {
        // GIVEN: A inserted post with a reaction
        insertStandalonePost()
        metisDao.insertReactions(listOf(reaction))

        // WHEN: Deleting the post
        metisDao.deletePostingWithClientSideId(clientPostId)

        // THEN: The reaction is deleted
        database.query("SELECT * FROM reactions", args = null).use {
            assertEquals(0, it.count)
        }
    }


    @Test
    fun testMessagesSentInQuickSuccessionAreShownInTheOrderTheyWereSent() = runBlocking {
        // GIVEN: 20 messages sent within four seconds, several per second, stored one by one as they arrive
        metisDao.insertUser(user)
        val firstCreationDate = Instant.parse("2026-12-17T15:46:31.661Z")
        val serverPostIds = (66L..85L).toList()
        serverPostIds.forEach { serverPostId ->
            val creationDate = firstCreationDate.plus(((serverPostId - 66) * 187).milliseconds)
            insertStandalonePost(serverPostId, creationDate, "post$serverPostId")
        }

        // WHEN: Loading the chat page by page
        val storedPosts = metisDao.queryCoursePosts(
            courseId = courseId,
            conversationId = conversationId,
            serverId = serverId,
        ).loadAsListInSmallPages()

        // THEN: The messages are ordered from the newest to the oldest message
        assertEquals(serverPostIds.reversed(), storedPosts.map { it.serverPostId })
    }

    @Test
    fun testPostsWithTheSameCreationDateAreOrderedByServerPostId() = runBlocking {
        // GIVEN: Posts with the same creation date, among them two posts that have not been sent to the server yet
        metisDao.insertUser(user)
        val creationDate = Instant.parse("2026-12-17T15:46:31Z")
        insertStandalonePost(67, creationDate, "post67")
        insertStandalonePost(null, creationDate, "unsentPostA")
        insertStandalonePost(66, creationDate, "post66")
        insertStandalonePost(null, creationDate, "unsentPostB")
        insertStandalonePost(68, creationDate, "post68")
        // AND: An older post with a higher server id, the creation date takes precedence over the server id
        insertStandalonePost(90, creationDate.minus(1.seconds), "post90")

        // WHEN: Querying the posts
        val storedPosts = metisDao.queryCoursePosts(
            courseId = courseId,
            conversationId = conversationId,
            serverId = serverId,
        ).loadAsList()

        // THEN: The unsent posts are the newest ones, the others follow their server ids
        assertEquals(
            listOf("unsentPostB", "unsentPostA", "post68", "post67", "post66", "post90"),
            storedPosts.map { it.clientPostId }
        )
    }

    @Test
    fun testLatestKnownPostOfTheSameCreationDateHasTheHighestServerPostId() = runBlocking {
        // GIVEN: Posts with the same creation date
        insertPostsWithTheSameCreationDateForLatestKnownPost()

        // WHEN: Querying the latest post known to the server
        val latestKnownPost = metisDao.queryLatestKnownPost(
            serverId = serverId,
            courseId = courseId,
            conversationId = conversationId,
            allowClientSidePost = false
        ).first()

        // THEN: It is the post with the highest server id
        assertEquals("post86", latestKnownPost?.clientPostId)
    }

    @Test
    fun testLatestPostOfTheSameCreationDateIsTheUnsentPost() = runBlocking {
        // GIVEN: Posts with the same creation date
        insertPostsWithTheSameCreationDateForLatestKnownPost()

        // WHEN: Querying the latest post including the posts that have not been sent yet
        val latestPost = metisDao.queryLatestKnownPost(
            serverId = serverId,
            courseId = courseId,
            conversationId = conversationId,
            allowClientSidePost = true
        ).first()

        // THEN: It is the post that has not been sent yet
        assertEquals("unsentPost", latestPost?.clientPostId)
    }

    @Test
    fun testAnswersWithTheSameCreationDateAreOrderedByServerPostId() = runBlocking {
        // GIVEN: A post with answers of the same creation date, among them two answers that have not been sent yet
        insertStandalonePost()
        val creationDate = Instant.parse("2026-12-17T15:46:31Z")
        insertAnswerPost(null, creationDate, "unsentAnswerB")
        insertAnswerPost(null, creationDate, "unsentAnswerA")
        insertAnswerPost(13, creationDate, "answer13")
        insertAnswerPost(12, creationDate, "answer12")
        insertAnswerPost(14, creationDate.minus(1.seconds), "answer14")

        // WHEN: Querying the post
        val storedPost = metisDao.queryCoursePosts(
            courseId = courseId,
            conversationId = conversationId,
            serverId = serverId,
        ).loadAsList().single()

        // THEN: The answers are ordered from the oldest to the newest, the unsent answers are the newest ones
        assertEquals(
            listOf("answer14", "answer12", "answer13", "unsentAnswerA", "unsentAnswerB"),
            storedPost.orderedAnswerPostings.map { it.clientPostId }
        )
    }

    private suspend fun insertPostsWithTheSameCreationDateForLatestKnownPost() {
        metisDao.insertUser(user)
        val creationDate = Instant.parse("2026-12-17T15:46:35Z")
        insertStandalonePost(84, creationDate, "post84")
        insertStandalonePost(null, creationDate, "unsentPost")
        insertStandalonePost(86, creationDate, "post86")
        insertStandalonePost(85, creationDate, "post85")
    }

    /**
     * Loads the posts in pages of 3 posts, so that posts of the same second are spread across several pages.
     */
    @SuppressLint("VisibleForTests")
    private suspend fun PagingSource<Int, PostPojo>.loadAsListInSmallPages(): List<PostPojo> =
        Pager(PagingConfig(pageSize = 3, initialLoadSize = 3, prefetchDistance = 1), pagingSourceFactory = { this })
            .flow
            .asSnapshot {
                scrollTo(50)
            }

    private suspend fun insertStandalonePost(serverPostId: Long?, creationDate: Instant, postId: String) {
        metisDao.insertBasePost(basePost.copy(postId = postId, creationDate = creationDate, updatedDate = null))
        metisDao.insertPost(
            StandalonePostingEntity(
                postId = postId,
                title = null,
                context = null,
                displayPriority = BasePostingEntity.DisplayPriority.NONE,
                resolved = false,
                liveCreated = false
            )
        )
        metisDao.insertPostMetisContext(metisContext.copy(clientPostId = postId, serverPostId = serverPostId))
    }

    private suspend fun insertAnswerPost(serverPostId: Long?, creationDate: Instant, postId: String) {
        metisDao.insertBasePost(
            basePost.copy(
                postId = postId,
                postingType = BasePostingEntity.PostingType.ANSWER,
                creationDate = creationDate,
                updatedDate = null
            )
        )
        metisDao.insertAnswerPosting(AnswerPostingEntity(postId = postId, parentPostId = clientPostId, resolvesPost = false))
        metisDao.insertPostMetisContext(
            metisContext.copy(
                clientPostId = postId,
                serverPostId = serverPostId,
                postingType = BasePostingEntity.PostingType.ANSWER
            )
        )
    }

    private suspend fun insertStandalonePost() {
        metisDao.insertUser(user)
        metisDao.insertBasePost(basePost)
        metisDao.insertPost(post)
        metisDao.insertPostMetisContext(metisContext)
    }
}