package de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks

object IrisDeeplinks {

    /**
     * Opens the Iris tab of a course, optionally with one of its chats.
     */
    object ToIris : ArtemisDeeplink() {
        override val path = "courses/{courseId}/iris?sessionId={sessionId}"
        override val type = Type.IN_APP_AND_WEB

        fun inAppLink(courseId: Long, sessionId: Long): String {
            return "$IN_APP_HOST/courses/$courseId/iris?sessionId=$sessionId"
        }
    }
}
