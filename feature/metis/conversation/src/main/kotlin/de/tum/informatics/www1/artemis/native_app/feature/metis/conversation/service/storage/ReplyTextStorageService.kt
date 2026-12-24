package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import kotlinx.coroutines.flow.Flow

/** A revision distinguishes a newer draft even when its body happens to match an older send. */
data class StoredReplyDraft(val text: String, val revision: String? = null)

/**
 * Stores the drafts of the composer. Drafts belong to the session of the given [SessionToken] and are only written while
 * that session is current.
 */
interface ReplyTextStorageService {
    suspend fun getStoredReplyText(
        serverHost: String,
        courseId: Long,
        conversationId: Long,
        postId: Long?
    ): String

    /**
     * @return false if the session of [token] is no longer current, then nothing is stored.
     */
    suspend fun updateStoredReplyText(
        token: SessionToken,
        serverHost: String,
        courseId: Long,
        conversationId: Long,
        postId: Long?,
        text: String
    ): Boolean

    fun observeStoredReplyDraft(
        serverHost: String,
        courseId: Long,
        conversationId: Long,
        postId: Long?
    ): Flow<StoredReplyDraft>

    /**
     * @return false if the session of [token] is no longer current, then nothing is stored.
     */
    suspend fun updateStoredReplyDraft(
        token: SessionToken,
        serverHost: String,
        courseId: Long,
        conversationId: Long,
        postId: Long?,
        draft: StoredReplyDraft
    ): Boolean

    /**
     * Atomically clears only the exact revision accepted by the send and returns the surviving draft.
     * @return null if the session of [token] is no longer current, then nothing is changed.
     */
    suspend fun clearStoredReplyDraftAfterSend(
        token: SessionToken,
        serverHost: String,
        courseId: Long,
        conversationId: Long,
        postId: Long?,
        sentDraft: StoredReplyDraft
    ): StoredReplyDraft?
}
