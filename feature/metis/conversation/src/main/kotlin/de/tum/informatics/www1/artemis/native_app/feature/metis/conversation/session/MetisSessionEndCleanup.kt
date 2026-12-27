package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.session

import android.content.Context
import androidx.work.WorkManager
import androidx.work.await
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl.clearAllReplyDrafts
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.CreateClientSidePostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.work.SendConversationPostWorker
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.MetisDatabaseProvider

/**
 * Removes the communication data of an ended session: pending posts, stored conversations, drafts and content shared from
 * other apps.
 */
internal class MetisSessionEndCleanup(
    private val context: Context,
    private val databaseProvider: MetisDatabaseProvider,
    private val pendingConversationShares: PendingConversationShares,
    private val workManager: () -> WorkManager = { WorkManager.getInstance(context) }
) : SessionEndCleanup {

    companion object {
        const val ID = "metis"

        /**
         * WorkManager tags every request with the class name of its worker.
         */
        private val POST_WORKER_TAGS = listOf(
            CreateClientSidePostWorker::class.java.name,
            SendConversationPostWorker::class.java.name
        )
    }

    override val id: String = ID

    override val order: Int = 20

    override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) = purge()

    override suspend fun hardPurge() = purge()

    private suspend fun purge() {
        pendingConversationShares.clear()
        POST_WORKER_TAGS.forEach { tag ->
            workManager().cancelAllWorkByTag(tag).await()
        }
        databaseProvider.metisDao.deleteAll()
        clearAllReplyDrafts(context)
    }
}
