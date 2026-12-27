package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service

/**
 * Removes the notifications of a conversation, e.g. after it was read on another device.
 * Implemented by the push module, so that the communication modules do not depend on it.
 */
interface ConversationNotificationRemover {

    /**
     * Removes the notifications of all messages and threads of the conversation from the notification tray.
     */
    suspend fun removeConversationNotifications(courseId: Long, conversationId: Long)
}
