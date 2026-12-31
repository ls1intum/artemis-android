package de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks

/**
 * Builds the links of the Artemis web client, used to share Artemis content out of the app.
 * The links of posts and answers are exactly the ones that the server puts into its notifications.
 * The server url may end with a slash or not and may contain a path.
 */
object ArtemisWebLinks {

    fun course(serverUrl: String, courseId: Long): String =
        relativePath(serverUrl, "/courses/$courseId")

    fun exercise(serverUrl: String, courseId: Long, exerciseId: Long): String =
        relativePath(serverUrl, ExerciseDeeplinks.ToExercise.markdownLink(courseId, exerciseId))

    fun lecture(serverUrl: String, courseId: Long, lectureId: Long): String =
        relativePath(serverUrl, LectureDeeplinks.ToLecture.markdownLink(courseId, lectureId))

    fun faq(serverUrl: String, courseId: Long, faqId: Long): String =
        relativePath(serverUrl, FaqDeeplinks.ToFaq.markdownLink(courseId, faqId))

    fun conversation(serverUrl: String, courseId: Long, conversationId: Long): String =
        relativePath(serverUrl, "/courses/$courseId/communication?conversationId=$conversationId")

    /**
     * A top-level post, as the server's new post notification links it.
     */
    fun post(serverUrl: String, courseId: Long, conversationId: Long, postId: Long): String =
        "${conversation(serverUrl, courseId, conversationId)}&focusPostId=$postId"

    /**
     * An answer, as the server's new answer notification links it: the thread of the parent post is opened and
     * the answer is highlighted.
     */
    fun answer(serverUrl: String, courseId: Long, conversationId: Long, parentId: Long, answerId: Long): String =
        "${post(serverUrl, courseId, conversationId, parentId)}&openThreadOnFocus=1&messageId=$parentId&focusReplyId=$answerId"

    /**
     * Joins the server url and a path that starts with a slash, such as the paths of Artemis references.
     */
    fun relativePath(serverUrl: String, path: String): String = serverUrl.trimEnd('/') + path
}
