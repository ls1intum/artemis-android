package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.impl

import android.annotation.SuppressLint
import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import de.tum.informatics.www1.artemis.native_app.core.common.defaultInternetWorkRequest
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostConfigurationBlock
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.CreatePostService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.service.CreatePostStatus
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.post.util.ForwardedSourcePostContent
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.CreateClientSidePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.SendConversationPostWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

internal class CreatePostServiceImpl(private val context: Context) : CreatePostService {

    override fun createPost(
        courseId: Long,
        conversationId: Long,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        configure: CreatePostConfigurationBlock
    ) {
        scheduleCreatePostWork(
            courseId = courseId,
            conversationId = conversationId,
            content = content,
            postType = BaseCreatePostWorker.PostType.POST,
            parentPostId = null,
            forwardedSourcePostList = forwardedSourcePostList,
            clientSidePostId = null,
            configure = configure
        )
    }

    override fun createAnswerPost(
        courseId: Long,
        conversationId: Long,
        parentPostId: Long,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        configure: CreatePostConfigurationBlock
    ) {
        scheduleCreatePostWork(
            courseId = courseId,
            conversationId = conversationId,
            content = content,
            postType = BaseCreatePostWorker.PostType.ANSWER_POST,
            parentPostId = parentPostId,
            forwardedSourcePostList = forwardedSourcePostList,
            clientSidePostId = null,
            configure = configure
        )
    }

    override suspend fun retryCreatePost(
        courseId: Long,
        conversationId: Long,
        clientSidePostId: String,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        configure: CreatePostConfigurationBlock
    ) {
        if (!canStartNewSend(clientSidePostId)) return

        scheduleCreatePostWork(
            courseId = courseId,
            conversationId = conversationId,
            content = content,
            postType = BaseCreatePostWorker.PostType.POST,
            parentPostId = null,
            forwardedSourcePostList = forwardedSourcePostList,
            clientSidePostId = clientSidePostId,
            configure = configure
        )
    }

    override suspend fun retryCreateAnswerPost(
        courseId: Long,
        conversationId: Long,
        parentPostId: Long,
        clientSidePostId: String,
        content: String,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        configure: CreatePostConfigurationBlock
    ) {
        if (!canStartNewSend(clientSidePostId)) return

        scheduleCreatePostWork(
            courseId = courseId,
            conversationId = conversationId,
            content = content,
            postType = BaseCreatePostWorker.PostType.ANSWER_POST,
            parentPostId = parentPostId,
            clientSidePostId = clientSidePostId,
            forwardedSourcePostList = forwardedSourcePostList,
            configure = configure
        )
    }

    override fun observeCreatePostWorkStatus(clientSidePostId: String): Flow<CreatePostStatus> {
        return WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(getWorkName(clientSidePostId))
            .map { info ->
                val failed =
                    info.any { it.state == WorkInfo.State.FAILED || it.state == WorkInfo.State.CANCELLED }
                val done = info.all { it.state == WorkInfo.State.SUCCEEDED }

                when {
                    failed -> CreatePostStatus.FAILED
                    done -> CreatePostStatus.FINISHED
                    else -> CreatePostStatus.PENDING
                }
            }
    }

    @SuppressLint("EnqueueWork")
    private fun scheduleCreatePostWork(
        courseId: Long,
        conversationId: Long,
        content: String,
        postType: BaseCreatePostWorker.PostType,
        parentPostId: Long?,
        forwardedSourcePostList: List<ForwardedSourcePostContent>,
        clientSidePostId: String?,
        configure: CreatePostConfigurationBlock
    ) {
        val postId = clientSidePostId ?: UUID.randomUUID().toString()

        val inputData = BaseCreatePostWorker.createWorkInput(
            courseId = courseId,
            conversationId = conversationId,
            clientSidePostId = postId,
            content = content,
            postType = postType,
            forwardedSourcePostList = forwardedSourcePostList,
            parentPostId = parentPostId
        )

        val createPostRequest = OneTimeWorkRequestBuilder<CreateClientSidePostWorker>()
            .setInputData(inputData)
            .build()

        val sendPostRequest =
            defaultInternetWorkRequest<SendConversationPostWorker>(inputData = inputData)

        if (clientSidePostId == null) {
            WorkManager
                .getInstance(context)
                .beginUniqueWork(
                    // We might need to change the workname here for duplicated method calls: https://github.com/ls1intum/artemis-android/issues/587#issuecomment-2897544603
                    getWorkName(postId),
                    ExistingWorkPolicy.REPLACE,
                    createPostRequest
                )
                .then(sendPostRequest)
                .let { configure(it, postId) }
                .enqueue()
        } else {
            WorkManager
                .getInstance(context)
                .beginUniqueWork(
                    getWorkName(clientSidePostId),
                    // Never replace a pending or running send: the server may already have received it.
                    ExistingWorkPolicy.KEEP,
                    sendPostRequest
                )
                .let { configure(it, postId) }
                .enqueue()
        }
    }

    /**
     * A manual retry may only send again if the recorded send worker itself failed. If it is still pending or running,
     * or if it succeeded and only a configured follow-up work failed, sending again would create a duplicate post.
     * Without a record (WorkManager prunes finished work of every state), it is unknown whether the send succeeded, so
     * no new send is started. [observeCreatePostWorkStatus] reports such a post as finished, so no retry is offered.
     */
    private suspend fun canStartNewSend(clientSidePostId: String): Boolean {
        val sendWorkInfos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWorkFlow(getWorkName(clientSidePostId))
            .first()
            .filter { SendConversationPostWorker::class.java.name in it.tags }

        return sendWorkInfos.isNotEmpty() && sendWorkInfos.all { it.state == WorkInfo.State.FAILED }
    }

    private fun getWorkName(clientSidePostId: String) = "UploadPost-$clientSidePostId"
}