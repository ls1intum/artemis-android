package de.tum.informatics.www1.artemis.native_app.core.websocket.impl

object WebsocketTopic {

    /**
     * Returns the topic for conversation updates for a course-wide conversation.
     */
    fun getCourseWideConversationUpdateTopic(courseId: Long): String {
        return "/topic/communication/courses/$courseId"
    }

    /**
     * Returns the topic for conversation updates for a non-course-wide conversation.
     */
    fun getNormalConversationUpdateTopic(userId: Long): String {
        return "/topic/user/$userId/notifications/conversations"
    }

    /**
     * Returns the topic for conversation meta updates. This includes channel creation, deletion,
     * and updates (like changing the channel name).
     */
    fun getConversationMetaUpdateTopic(courseId: Long, userId: Long): String {
        return "/user/topic/communication/courses/$courseId/conversations/user/$userId"
    }

    /**
     * Returns the topic on which the server reports conversations of the course that the user has read, also on
     * another device or in the browser.
     */
    fun getConversationReadTopic(courseId: Long, userId: Long): String {
        return "/user/topic/communication/courses/$courseId/conversations/user/$userId/read"
    }

    /**
     * Returns the topic for everything that happens in a chat of the user with Iris.
     */
    fun getIrisSessionTopic(sessionId: Long): String {
        return "/user/topic/iris/$sessionId"
    }
}
