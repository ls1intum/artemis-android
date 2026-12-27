package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager

class ConversationNotificationRemoverImpl(
    private val communicationNotificationManager: CommunicationNotificationManager,
    private val sessionGate: SessionGate
) : ConversationNotificationRemover {

    override suspend fun removeConversationNotifications(courseId: Long, conversationId: Long) {
        val token = sessionGate.currentSnapshot()?.token ?: return
        sessionGate.commitIfCurrent(token) {
            communicationNotificationManager.deleteConversationCommunications(courseId, conversationId)
        }
    }
}
