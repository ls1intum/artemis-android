package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.core.common.ArtemisNotificationChannel
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.onSuccess
import de.tum.informatics.www1.artemis.native_app.core.datastore.ArtemisNotificationManager
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.network.MetisModificationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.MetisStorageService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.network.MetisService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.post.util.ForwardedSourcePostContent
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker.PostType
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisContext
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.AnswerPost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.DisplayPriority
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ForwardedMessage
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.IBasePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.PostingType
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.getConversation
import kotlinx.coroutines.flow.first
import kotlin.time.Clock

/**
 * Worker that uploads a post or answer post to the Artemis server.
 * If the input is invalid, the worker fails.
 * If the input is valid, but the reply could not be uploaded, the worker will schedule a retry.
 * If the upload failed 5 times, the worker will fail and pop a notification to notify the user about the failure.
 */
class SendConversationPostWorker(
    appContext: Context,
    params: WorkerParameters,
    private val metisModificationService: MetisModificationService,
    private val metisStorageService: MetisStorageService,
    private val metisService: MetisService,
    private val serverConfigurationService: ServerConfigurationService,
    private val conversationService: ConversationService,
    sessionGate: SessionGate
) : BaseCreatePostWorker(appContext, params, sessionGate) {

    companion object {
        private const val TAG = "ReplyWorker"
    }

    /**
     * The session that scheduled the work ended, no further request may be sent with its credentials.
     */
    private class SessionEndedException : Exception()

    override suspend fun doWork(
        session: SessionSnapshot,
        courseId: Long,
        conversationId: Long,
        clientSidePostId: String,
        content: String,
        postType: PostType,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        parentPostId: Long?
    ): Result {
        Log.d(TAG, "Starting send post to server. ClientSidePostId=$clientSidePostId")

        val getErrorReturnType: suspend () -> Result = if (runAttemptCount > 5) {
            {
                popFailureNotification(
                    token = session.token,
                    type = postType,
                    content = content,
                    courseId = courseId,
                    conversationId = conversationId,
                    parentPostId = parentPostId
                )
                Result.failure()
            }
        } else {
            { Result.retry() }
        }

        // The upload uses the credentials of the session that scheduled the work, the result is only stored for it.
        val serverUrl = session.token.serverUrl
        val host = serverConfigurationService.host.first()
        val metisContext = MetisContext.Conversation(courseId, conversationId)

        return try {
            uploadAndStore(
                session = session,
                courseId = courseId,
                conversationId = conversationId,
                clientSidePostId = clientSidePostId,
                content = content,
                postType = postType,
                forwardedSourcePostList = forwardedSourcePostList,
                parentPostId = parentPostId,
                serverUrl = serverUrl,
                host = host,
                metisContext = metisContext,
                getErrorReturnType = getErrorReturnType
            )
        } catch (e: SessionEndedException) {
            Log.d(TAG, "The session ended before the post was sent. ClientSidePostId=$clientSidePostId")
            Result.failure()
        }
    }

    private suspend fun uploadAndStore(
        session: SessionSnapshot,
        courseId: Long,
        conversationId: Long,
        clientSidePostId: String,
        content: String,
        postType: PostType,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        parentPostId: Long?,
        serverUrl: String,
        host: String,
        metisContext: MetisContext.Conversation,
        getErrorReturnType: suspend () -> Result
    ): Result {
        return when (postType) {
            PostType.POST -> {
                uploadPost(
                    token = session.token,
                    courseId = courseId,
                    conversationId = conversationId,
                    content = content,
                    forwardedSourcePostList = forwardedSourcePostList,
                    serverUrl = serverUrl,
                    authToken = session.authToken
                ).onSuccess { post ->
                    metisStorageService.upgradeClientSidePost(
                        token = session.token,
                        host = host,
                        metisContext = metisContext,
                        clientSidePostId = clientSidePostId,
                        post = post
                    )
                }
            }

            PostType.ANSWER_POST -> {
                // Must not be null!
                if (parentPostId == null) return Result.failure()

                uploadAnswerPost(
                    token = session.token,
                    courseId = courseId,
                    conversationId = conversationId,
                    postId = parentPostId,
                    content = content,
                    forwardedSourcePostList = forwardedSourcePostList,
                    serverUrl = serverUrl,
                    authToken = session.authToken
                ).onSuccess { post ->
                    metisStorageService.upgradeClientSideAnswerPost(
                        token = session.token,
                        host = host,
                        metisContext = metisContext,
                        clientSidePostId = clientSidePostId,
                        post = post
                    )
                }
            }
        }.map(mapSuccess = { Result.success() }, mapFailure = { getErrorReturnType() })
    }

    /**
     * Checked right before every request: the session may have ended since the work was validated.
     * @throws SessionEndedException if the session of [token] is no longer current.
     */
    private fun ensureCurrent(token: SessionToken) {
        if (!sessionGate.isCurrent(token)) throw SessionEndedException()
    }

    private suspend fun uploadPost(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        serverUrl: String,
        authToken: String
    ): NetworkResponse<StandalonePost> {
        return loadConversation(
            token = token,
            courseId = courseId,
            conversationId = conversationId,
            authToken = authToken,
            serverUrl = serverUrl
        ).then { conversation ->
            ensureCurrent(token)
            metisModificationService.createPost(
                context = MetisContext.Conversation(courseId, conversationId),
                post = StandalonePost(
                    id = null,
                    title = null,
                    tags = null,
                    hasForwardedMessages = forwardedSourcePostList.isNotEmpty(),
                    content = content,
                    conversation = conversation,
                    creationDate = Clock.System.now(),
                    displayPriority = DisplayPriority.NONE
                ),
                serverUrl = serverUrl,
                authToken = authToken
            ).onSuccess {
                if (forwardedSourcePostList.isNotEmpty()) {
                    createForwardedMessages(
                        token = token,
                        destinationPost = it,
                        forwardedSourcePostList = forwardedSourcePostList,
                        destinationType = PostingType.POST,
                        metisContext = MetisContext.Conversation(courseId, conversationId),
                        serverUrl = serverUrl,
                        authToken = authToken
                    )
                }
            }
        }
    }

    private suspend fun uploadAnswerPost(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        postId: Long,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        serverUrl: String,
        authToken: String
    ): NetworkResponse<AnswerPost> {
        return loadConversation(
            token = token,
            courseId = courseId,
            conversationId = conversationId,
            authToken = authToken,
            serverUrl = serverUrl
        ).then { conversation ->
            ensureCurrent(token)
            metisModificationService.createAnswerPost(
                context = MetisContext.Conversation(courseId, conversationId),
                post = AnswerPost(
                    content = content,
                    hasForwardedMessages = forwardedSourcePostList.isNotEmpty(),
                    post = StandalonePost(
                        id = postId,
                        conversation = conversation
                    ),
                    creationDate = Clock.System.now()
                ),
                serverUrl = serverUrl,
                authToken = authToken
            ).onSuccess {
                if (forwardedSourcePostList.isNotEmpty()) {
                    createForwardedMessages(
                        token = token,
                        destinationPost = it,
                        forwardedSourcePostList = forwardedSourcePostList,
                        destinationType = PostingType.ANSWER,
                        metisContext = MetisContext.Conversation(courseId, conversationId),
                        serverUrl = serverUrl,
                        authToken = authToken
                    )
                }
            }
        }
    }

    private suspend fun loadConversation(
        token: SessionToken,
        courseId: Long,
        conversationId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Conversation> {
        ensureCurrent(token)
        return conversationService.getConversation(
            courseId = courseId,
            conversationId = conversationId,
            authToken = authToken,
            serverUrl = serverUrl
        )
    }

    /**
     * The notification shows the content of the post, so it is only posted while the session of [token] is current.
     */
    private suspend fun popFailureNotification(
        token: SessionToken,
        type: PostType,
        content: String,
        courseId: Long,
        conversationId: Long,
        parentPostId: Long?
    ) {
        val id = ArtemisNotificationManager.getNextNotificationId(applicationContext)

        val title = when (type) {
            PostType.POST -> R.string.push_notification_send_post_failed_title
            PostType.ANSWER_POST -> R.string.push_notification_send_answer_post_failed_title
        }

        val message = when (type) {
            PostType.POST -> R.string.push_notification_send_post_failed_message
            PostType.ANSWER_POST -> R.string.push_notification_send_answer_post_failed_message
        }

        val notification =
            NotificationCompat.Builder(
                applicationContext,
                ArtemisNotificationChannel.MiscNotificationChannel.id
            )
                .setSmallIcon(R.drawable.baseline_sms_failed_24)
                .setContentTitle(applicationContext.getString(title))
                .setContentText(
                    applicationContext.getString(
                        message,
                        content
                    )
                )
                .setContentIntent(
                    buildSendFailureContentIntent(
                        context = applicationContext,
                        requestCode = id,
                        type = type,
                        courseId = courseId,
                        conversationId = conversationId,
                        parentPostId = parentPostId
                    )
                )
                .setAutoCancel(true)
                .build()

        sessionGate.commitIfCurrent(token) {
            try {
                NotificationManagerCompat
                    .from(applicationContext)
                    .notify(id, notification)
            } catch (e: SecurityException) {
                Log.e(TAG, "Could not push reply notification due to missing permission")
            }
        }
    }

    private suspend fun createForwardedMessages(
        token: SessionToken,
        destinationPost: IBasePost,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        destinationType: PostingType,
        metisContext: MetisContext,
        serverUrl: String,
        authToken: String
    ) {
        forwardedSourcePostList.forEach { forwardedSourcePostContent ->
            val forwardedMessage = ForwardedMessage(
                sourceId = forwardedSourcePostContent.sourcePostId,
                sourceType = forwardedSourcePostContent.sourcePostType,
                destinationPostId = if (destinationType == PostingType.POST) destinationPost.serverPostId else null,
                destinationAnswerPostId = if (destinationType == PostingType.ANSWER) destinationPost.serverPostId else null,
                id = null,
                content = destinationPost.content
            )

            ensureCurrent(token)
            metisService.createForwardedMessage(
                metisContext = metisContext,
                forwardedMessage = forwardedMessage,
                serverUrl = serverUrl,
                authToken = authToken
            ).orThrow("Failed to create forwarded message")
        }
    }
}

private const val MAIN_ACTIVITY_CLASS_NAME =
    "de.tum.informatics.www1.artemis.native_app.android.ui.MainActivity"

/**
 * Builds the intent that opens the conversation (for a post) or the thread (for an answer post)
 * when the user taps the notification about a message that could not be sent.
 */
internal fun buildSendFailureContentIntent(
    context: Context,
    requestCode: Int,
    type: PostType,
    courseId: Long,
    conversationId: Long,
    parentPostId: Long?
): PendingIntent {
    val deeplink = if (type == PostType.ANSWER_POST && parentPostId != null) {
        CommunicationDeeplinks.ToPostById.inAppLink(courseId, conversationId, parentPostId)
    } else {
        // Opened from the conversation overview of the course, so that back navigates there, as for push notifications.
        CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, conversationId)
    }

    val intent = Intent(Intent.ACTION_VIEW, deeplink.toUri())
        .setClassName(context, MAIN_ACTIVITY_CLASS_NAME)

    return PendingIntent.getActivity(
        context,
        requestCode,
        intent,
        PendingIntent.FLAG_IMMUTABLE
    )
}
