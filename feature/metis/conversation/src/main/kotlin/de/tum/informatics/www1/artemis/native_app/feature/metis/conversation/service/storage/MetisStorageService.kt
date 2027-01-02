package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage

import androidx.paging.PagingSource
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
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
 *
 * Every write belongs to the session of the given [SessionToken] and is only committed while that session is current
 * (see SessionGate.commitIfCurrent). Each write is one gated call that contains its whole database transaction, so it
 * must not be called inside another gated commit or database transaction.
 */
interface MetisStorageService {

    /**
     * Permanently store the given posts. If a post with an identical id already exists, the existing post is updated.
     * The answer posts are also updated by either being inserted or updated.
     * @return false if the session of [token] is no longer current, then nothing is stored.
     */
    suspend fun insertOrUpdatePosts(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        posts: List<StandalonePost>
    ): Boolean

    /**
     * Stores the post loaded from the server like [insertOrUpdatePosts] and reads it back in the same transaction.
     * @return the stored post, or null if the session of [token] is no longer current or the post could not be stored.
     */
    suspend fun insertOrUpdatePostAndLoad(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        post: StandalonePost
    ): PostPojo?

    /**
     * Inserts the posts into the db that do not exist yet, and updates the ones that already exist, matching by server id.
     *
     * However, all posts between the oldest and newest post in [posts] that are not present in the list but exist in the db are removed.
     * If [removeAllOlderPosts] is set to true, all posts that are older than the oldest post in [posts] are also removed.
     * @return false if the session of [token] is no longer current, then nothing is changed.
     */
    suspend fun insertOrUpdatePostsAndRemoveDeletedPosts(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        posts: List<StandalonePost>,
        removeAllOlderPosts: Boolean
    ): Boolean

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
     * @return false if the session of [token] is no longer current, then nothing is changed.
     */
    suspend fun insertOrUpdatePostsAndRemoveDeletedNewestPosts(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        posts: List<StandalonePost>,
        firstPage: List<StandalonePost>,
        deletionCandidates: List<StandalonePostSnapshot>,
        removeAllOlderPosts: Boolean
    ): Boolean

    /**
     * Insert a post which has not been sent to the server yet and, thus, does nto have a server side post id yet.
     * @return false if the session of [token] is no longer current, then nothing is stored.
     */
    suspend fun insertClientSidePost(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        post: BasePost,
        clientSidePostId: String
    ): Boolean

    /**
     * Assigns a post previously created using [insertClientSidePost] a server side post. Therefore, the post will be transformed to a regular
     * post. Also updates all fields of the post in the db with the values of [post].
     */
    suspend fun upgradeClientSidePost(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        clientSidePostId: String,
        post: StandalonePost
    ): Boolean

    /**
     * Assigns a post previously created using [insertClientSidePost] a server side post. Therefore, the post will be transformed to a regular
     * post. Also updates all fields of the post in the db with the values of [post].
     */
    suspend fun upgradeClientSideAnswerPost(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        clientSidePostId: String,
        post: AnswerPost
    ): Boolean

    /**
     * Update the post with the same id in the database. If this post does not exist, no action is taken.
     *
     * @param isLiveUpdate if [post] comes from the websocket. Such a message goes to several users, so its bookmarks
     * are not those of this user, and the stored bookmarks of the post and its answers are kept.
     */
    suspend fun updatePost(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        post: StandalonePost,
        isLiveUpdate: Boolean = false
    ): Boolean

    /**
     * Insert a post that has been created live and are thus not sent by a regular rest request.
     * @return the client side post id of the created post or null, if the creation of the post failed or the session of
     * [token] is no longer current.
     */
    suspend fun insertLiveCreatedPost(
        token: SessionToken,
        host: String,
        metisContext: MetisContext,
        post: StandalonePost
    ): String?

    /**
     * Deletes the posts with the given post ids. Can delete both answer and standalone posts.
     */
    suspend fun deletePosts(token: SessionToken, host: String, postIds: List<Long>): Boolean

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