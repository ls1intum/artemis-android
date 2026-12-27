package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.ConversationNotificationRemover
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager

class ConversationNotificationRemoverImpl(
    private val communicationNotificationManager: CommunicationNotificationManager
) : ConversationNotificationRemover {

    override suspend fun removeConversationNotifications(courseId: Long, conversationId: Long) =
        communicationNotificationManager.deleteConversationCommunications(courseId, conversationId)
}
