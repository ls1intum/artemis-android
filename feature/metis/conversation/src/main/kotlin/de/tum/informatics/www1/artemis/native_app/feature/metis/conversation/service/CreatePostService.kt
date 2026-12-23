package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service

import androidx.work.WorkContinuation
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.CreatePostStatus
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.post.util.ForwardedSourcePostContent
import kotlinx.coroutines.flow.Flow

typealias CreatePostConfigurationBlock = WorkContinuation.(clientSidePostId: String) -> WorkContinuation

/**
 * Schedules the upload of posts for the session of the given [SessionToken]. The work is only enqueued while that
 * session is current, and it only runs for that session.
 */
interface CreatePostService {

    /**
     * @return true if the post was accepted, i.e. its work was enqueued successfully for the current session of
     * [token]; false if the session is no longer current or enqueueing failed.
     */
    suspend fun createPost(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent> = emptyList(),
        configure: CreatePostConfigurationBlock = { this }
    ): Boolean

    /**
     * Only sends again if the recorded send failed, so that no post is sent twice.
     * @return true if the retry was accepted, see [createPost]; false also if there is nothing to send again.
     */
    suspend fun retryCreatePost(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        clientSidePostId: String,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent> = emptyList(),
        configure: CreatePostConfigurationBlock = { this }
    ): Boolean

    /**
     * @return true if the answer post was accepted, see [createPost].
     */
    suspend fun createAnswerPost(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        parentPostId: Long,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent> = emptyList(),
        configure: CreatePostConfigurationBlock = { this }
    ): Boolean

    /**
     * Only sends again if the recorded send failed, so that no post is sent twice.
     * @return true if the retry was accepted, see [createPost]; false also if there is nothing to send again.
     */
    suspend fun retryCreateAnswerPost(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        parentPostId: Long,
        clientSidePostId: String,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent> = emptyList(),
        configure: CreatePostConfigurationBlock = { this }
    ): Boolean

    /**
     * Like [createPost], but without checking the session: only for callers that already run inside
     * SessionGate.commitIfCurrent of [token], e.g. notification actions, because gated commits cannot be nested.
     * @return true if the work was enqueued successfully.
     */
    suspend fun enqueueCreatePostInCommit(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        content: String,
        configure: CreatePostConfigurationBlock = { this }
    ): Boolean

    /**
     * Like [createAnswerPost], see [enqueueCreatePostInCommit].
     */
    suspend fun enqueueCreateAnswerPostInCommit(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        parentPostId: Long,
        content: String,
        configure: CreatePostConfigurationBlock = { this }
    ): Boolean

    fun observeCreatePostWorkStatus(clientSidePostId: String): Flow<CreatePostStatus>
}
