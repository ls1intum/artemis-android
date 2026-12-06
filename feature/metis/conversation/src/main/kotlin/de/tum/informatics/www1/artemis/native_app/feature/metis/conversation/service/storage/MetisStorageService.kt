package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage

import androidx.paging.PagingSource
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.AnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.BasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.entities.BasePostingEntity
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.PostPojo
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.db.pojo.StandalonePostSnapshot
import kotlinx.coroutines.flow.Flow

/**
 * Permanently store metis communication entities. Also allows reading from the metis storage service.
 * This class does not perform any networking.
 */
interface MetisStorageService {

    suspend fun <T> withTransaction(
        block: suspend () -> T
    ): T

    /**
     * Permanently store the given posts. If a post with an identical id already exists, the existing post is updated.
     * The answer posts are also updated by either being inserted or updated.
     */
    suspend fun insertOrUpdatePosts(
        host: String,
        metisContext: MetisContext,
        posts: List<StandalonePost>
    )

    /**
     * Inserts the posts into the db that do not exist yet, and updates the ones that already exist, matching by server id.
     *
     * However, all posts between the oldest and newest post in [posts] that are not present in the list but exist in the db are removed.
     * If [removeAllOlderPosts] is set to true, all posts that are older than the oldest post in [posts] are also removed.
     */
    suspend fun insertOrUpdatePostsAndRemoveDeletedPosts(
        host: String,
        metisContext: MetisContext,
        posts: List<StandalonePost>,
        removeAllOlderPosts: Boolean
    )

    /**
     * Returns the standalone posts of the given context that are known to the server.
     * Take this snapshot before requesting the first page and pass it to [insertOrUpdatePostsAndRemoveDeletedNewestPosts].
     */
    suspend fun getServerSidePostSnapshots(host: String, metisContext: MetisContext): List<StandalonePostSnapshot>

    /**
     * Inserts the posts into the db that do not exist yet, and updates the ones that already exist, matching by server id.
     *
     * Removes every post of [deletionCandidates] that is no longer returned by the server, judged by [firstPage] alone,
     * the first page of the posts sorted by date in descending order: a candidate is removed if it is not contained in [firstPage]
     * and it is newer than the oldest post in [firstPage]. If [firstPage] is empty, all candidates are removed.
     * Posts that are not in [deletionCandidates], like posts that are not sent yet, are never removed by this check.
     *
     * If [removeAllOlderPosts] is set to true, all posts that are older than the oldest post in [posts] are also removed.
     */
    suspend fun insertOrUpdatePostsAndRemoveDeletedNewestPosts(
        host: String,
        metisContext: MetisContext,
        posts: List<StandalonePost>,
        firstPage: List<StandalonePost>,
        deletionCandidates: List<StandalonePostSnapshot>,
        removeAllOlderPosts: Boolean
    )

    /**
     * Insert a post which has not been sent to the server yet and, thus, does nto have a server side post id yet.
     * @return the client side post id for future referencing or null if inserting the post failed.
     */
    suspend fun insertClientSidePost(
        host: String,
        metisContext: MetisContext,
        post: BasePost,
        clientSidePostId: String
    )

    /**
     * Assigns a post previously created using [insertClientSidePost] a server side post. Therefore, the post will be transformed to a regular
     * post. Also updates all fields of the post in the db with the values of [post].
     */
    suspend fun upgradeClientSidePost(host: String, metisContext: MetisContext, clientSidePostId: String, post: StandalonePost)

    /**
     * Assigns a post previously created using [insertClientSidePost] a server side post. Therefore, the post will be transformed to a regular
     * post. Also updates all fields of the post in the db with the values of [post].
     */
    suspend fun upgradeClientSideAnswerPost(host: String, metisContext: MetisContext, clientSidePostId: String, post: AnswerPost)

    /**
     * Update the post with the same id in the database. If this post does not exist, no action is taken.
     */
    suspend fun updatePost(host: String, metisContext: MetisContext, post: StandalonePost)

    /**
     * Insert a post that has been created live and are thus not sent by a regular rest request.
     * @return the client side post id of the created post or null, if the creation of the post failed
     */
    suspend fun insertLiveCreatedPost(host: String, metisContext: MetisContext, post: StandalonePost): String?

    /**
     * Deletes the posts with the given post ids. Can delete both answer and standalone posts.
     */
    suspend fun deletePosts(host: String, postIds: List<Long>)

    fun getStoredPosts(
        serverId: String,
        metisContext: MetisContext
    ): PagingSource<Int, PostPojo>

    fun getLatestKnownPost(
        serverId: String,
        metisContext: MetisContext,
        allowClientSidePost: Boolean
    ): Flow<PostPojo?>

    /**
     * Query the given post with the given client post id.
     * Automatically emits when the post may have changed.
     */
    fun getStandalonePost(clientPostId: String): Flow<PostPojo?>

    /**
     * Return the amount of posts cached from the rest calls.
     * WARNING: This does ignore live created posts.
     */
    suspend fun getCachedPostCount(host: String, metisContext: MetisContext): Int

    suspend fun getServerSidePostId(host: String, clientSidePostId: String): Long

    suspend fun getClientSidePostId(
        host: String,
        serverSidePostId: Long,
        postingType: BasePostingEntity.PostingType
    ): String?
}