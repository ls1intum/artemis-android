package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import androidx.work.OneTimeWorkRequestBuilder
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostConfigurationBlock
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.BaseCommunicationNotificationReceiver
import org.koin.core.component.get

/**
 * onReceive will be called by the reply action of the notification.
 * This receiver schedules a reply job to upload the reply: a new message in the conversation for the notification of
 * a conversation, an answer to the root post for the notification of a thread.
 */
class ReplyReceiver : BaseCommunicationNotificationReceiver() {

    companion object {
        const val REPLY_INTENT_KEY = "reply_text_key"
    }

    override suspend fun onReceive(
        token: SessionToken,
        communicationEntity: PushCommunicationEntity,
        context: Context,
        intent: Intent
    ) {
        // Notifications that were posted before the action was removed may still offer it.
        if (!communicationEntity.supportsReply) return

        val remoteInput = RemoteInput.getResultsFromIntent(intent) ?: return
        val response = remoteInput.getCharSequence(REPLY_INTENT_KEY).toString()
        if (response.isBlank()) return

        val metisContext = communicationEntity.target.metisContext
        if (metisContext.courseId <= 0L || metisContext.conversationId <= 0L) return

        // This already runs inside the gated commit of the notification's session.
        val createPostService: CreatePostService = get()
        when (communicationEntity.kind) {
            PushCommunicationKind.CONVERSATION -> createPostService.enqueueCreatePostInCommit(
                token = token,
                courseId = metisContext.courseId,
                conversationId = metisContext.conversationId,
                content = response,
                configure = updateNotificationAfterUpload(
                    token = token,
                    communicationEntity = communicationEntity,
                    response = response,
                    postType = BaseCreatePostWorker.PostType.POST,
                    parentPostId = null
                )
            )

            // The key of a thread is the id of its root post.
            PushCommunicationKind.THREAD -> createPostService.enqueueCreateAnswerPostInCommit(
                token = token,
                courseId = metisContext.courseId,
                conversationId = metisContext.conversationId,
                parentPostId = communicationEntity.parentId,
                content = response,
                configure = updateNotificationAfterUpload(
                    token = token,
                    communicationEntity = communicationEntity,
                    response = response,
                    postType = BaseCreatePostWorker.PostType.ANSWER_POST,
                    parentPostId = communicationEntity.parentId
                )
            )

            // Channel management notifications offer no reply.
            PushCommunicationKind.CHANNEL_MANAGEMENT -> Unit
        }
    }

    /**
     * Adds the reply to the notification once it was sent. The notification is identified by its own key and
     * notification id, independent of the post the reply belongs to on the server.
     */
    @SuppressLint("EnqueueWork")        // This is already done in CreatePostServiceImpl.scheduleCreatePostWork
    private fun updateNotificationAfterUpload(
        token: SessionToken,
        communicationEntity: PushCommunicationEntity,
        response: String,
        postType: BaseCreatePostWorker.PostType,
        parentPostId: Long?
    ): CreatePostConfigurationBlock = { clientSidePostId ->
        val metisContext = communicationEntity.target.metisContext
        then(
            OneTimeWorkRequestBuilder<UpdateReplyNotificationWorker>()
                .setInputData(
                    UpdateReplyNotificationWorker.createWorkInput(
                        postInput = BaseCreatePostWorker.createWorkInput(
                            token = token,
                            courseId = metisContext.courseId,
                            conversationId = metisContext.conversationId,
                            clientSidePostId = clientSidePostId,
                            content = response,
                            postType = postType,
                            parentPostId = parentPostId
                        ),
                        key = communicationEntity.key,
                        notificationId = communicationEntity.notificationId
                    )
                )
                .build()
        )
    }
}
