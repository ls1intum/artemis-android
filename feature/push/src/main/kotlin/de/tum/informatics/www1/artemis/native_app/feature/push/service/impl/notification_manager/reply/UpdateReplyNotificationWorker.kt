package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.reply

import android.content.Context
import androidx.work.Data
import androidx.work.WorkerParameters
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.shared.ui.post.util.ForwardedSourcePostContent
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.BaseCreatePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.humanReadableName
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationKind
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import kotlin.time.Clock

/**
 * Adds a reply that the user sent from a notification to that notification.
 */
class UpdateReplyNotificationWorker(
    appContext: Context,
    params: WorkerParameters,
    private val accountDataService: AccountDataService,
    private val communicationNotificationManager: CommunicationNotificationManager,
    sessionGate: SessionGate,
) : BaseCreatePostWorker(appContext, params, sessionGate) {

    companion object {
        private const val KEY_COMMUNICATION_KIND = "push_communication_kind"
        private const val KEY_COMMUNICATION_ID = "push_communication_id"
        private const val KEY_NOTIFICATION_ID = "push_communication_notification_id"

        fun createWorkInput(postInput: Data, key: PushCommunicationKey, notificationId: Int): Data {
            return Data.Builder()
                .putAll(postInput)
                .putString(KEY_COMMUNICATION_KIND, key.kind.name)
                .putLong(KEY_COMMUNICATION_ID, key.id)
                .putInt(KEY_NOTIFICATION_ID, notificationId)
                .build()
        }
    }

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
        // Work scheduled by older app versions has no key. Its notification was removed when the database was migrated.
        val kind = inputData.getString(KEY_COMMUNICATION_KIND)
            ?.let { name -> PushCommunicationKind.entries.firstOrNull { it.name == name } }
            ?: return Result.success()
        val key = PushCommunicationKey(kind, inputData.getLong(KEY_COMMUNICATION_ID, 0))
        val notificationId = inputData.getInt(KEY_NOTIFICATION_ID, 0)

        // The notification was cleared in the meantime, there is nothing to update.
        if (!communicationNotificationManager.hasCommunication(key, notificationId)) return Result.success()

        val accountData = accountDataService.getAccountData()

        return when (accountData) {
            is NetworkResponse.Response -> {
                val account = accountData.data

                // Only shown while the session that sent the reply is current.
                communicationNotificationManager.addSelfMessage(
                    token = session.token,
                    key = key,
                    notificationId = notificationId,
                    // The same id as the author id of received messages, so that the message is shown as the user's.
                    authorId = account.id.toString(),
                    authorName = account.humanReadableName,
                    authorImageUrl = account.imageUrl,
                    body = content,
                    date = Clock.System.now()
                )

                Result.success()
            }

            is NetworkResponse.Failure -> Result.failure()
        }
    }
}
