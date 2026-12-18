package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

/**
 * The extras of the intent that opens a conversation in the bubble of its notification. Defined here, because this
 * module builds the intent but cannot see the bubble activity of the app, which reads them.
 */
object ConversationBubbleExtras {
    /**
     * A Long, the bubble activity does not open the conversation without it.
     */
    const val COURSE_ID = "courseId"

    /**
     * A Long, the bubble activity does not open the conversation without it.
     */
    const val CONVERSATION_ID = "conversationId"

    /**
     * The [notificationAccountScope] that the notification was posted for.
     */
    const val ACCOUNT_SCOPE = "accountScope"
}
