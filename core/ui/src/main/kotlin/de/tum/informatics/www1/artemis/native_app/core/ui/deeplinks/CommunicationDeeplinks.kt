package de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks

import android.net.Uri

object CommunicationDeeplinks {

    /**
     * Opens the communication tab of a course, optionally with a conversation opened from its conversation overview,
     * so that going back from the conversation shows the overview. Used for notifications and for the web links
     * of conversations, posts and answers that are shared out of the app (the further query parameters of the
     * web links, such as `focusPostId`, are ignored). In-app links use [ToConversation].
     */
    object ToCourseCommunication : ArtemisDeeplink() {
        override val path = "courses/{courseId}/communication?conversationId={conversationId}"
        override val type = Type.IN_APP_AND_WEB

        fun inAppLink(courseId: Long, conversationId: Long? = null): String {
            val link = "$IN_APP_HOST/courses/$courseId/communication"
            return if (conversationId == null) link else "$link?conversationId=$conversationId"
        }
    }

    /**
     * Opens the picker of the course and the conversation for a share to the app itself, see PendingConversationShares.
     * Only the app builds this link, but any app can launch it: an unknown request id opens nothing.
     */
    object ToSharePicker : ArtemisDeeplink() {
        override val path = "share-picker?request={requestId}"
        override val type = Type.ONLY_IN_APP

        fun inAppLink(requestId: String): String = "$IN_APP_HOST/share-picker?request=${Uri.encode(requestId)}"
    }

    object ToConversation : ArtemisDeeplink() {
        override val path = "courses/{courseId}/messages?conversationId={conversationId}"
        override val type = Type.IN_APP_AND_WEB

        fun inAppLink(courseId: Long, conversationId: Long): String {
            return "$IN_APP_HOST/courses/$courseId/messages?conversationId=$conversationId"
        }
    }

    object ToOneToOneChatByUsername : ArtemisDeeplink() {
        override val path = "courses/{courseId}/messages?username={username}"
        override val type = Type.IN_APP_AND_WEB

        fun inAppLink(courseId: Long, username: String): String {
            return "$IN_APP_HOST/courses/$courseId/messages?username=$username"
        }
    }

    object ToOneToOneChatByUserId : ArtemisDeeplink() {
        override val path = "courses/{courseId}/messages?userId={userId}"
        override val type = Type.IN_APP_AND_WEB

        fun inAppLink(courseId: Long, userId: Long): String {
            return "$IN_APP_HOST/courses/$courseId/messages?userId=$userId"
        }
    }

    object ToPostById: ArtemisDeeplink() {
        override val path = "courses/{courseId}/{conversationId}/{postId}"
        override val type = Type.ONLY_IN_APP

        fun inAppLink(courseId: Long, conversationId: Long, postId: Long): String {
            return "$IN_APP_HOST/courses/$courseId/$conversationId/$postId"
        }
    }
}