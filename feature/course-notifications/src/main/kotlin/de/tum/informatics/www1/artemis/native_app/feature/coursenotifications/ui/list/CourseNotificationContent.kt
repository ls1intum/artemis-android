package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CourseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.ExerciseDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.IrisDeeplinks
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.LectureDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.R
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationParameters
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.UnknownNotificationType

/**
 * What a row of the notification list shows and opens, exactly as the iOS app does: a title, an optional subtitle,
 * an optional body, the author of a message as icon, and the in-app link a tap opens.
 */
internal data class CourseNotificationContent(
    val title: String,
    val subtitle: String?,
    val body: String?,
    val author: Author?,
    val deeplink: String?
) {
    /**
     * The iOS app shows the profile picture if there is one, otherwise the initials if name and id are known.
     */
    data class Author(
        val id: Long?,
        val name: String?,
        val imageUrl: String?
    )
}

private fun authorOrNull(id: Long?, name: String?, imageUrl: String?): CourseNotificationContent.Author? =
    if (imageUrl != null || (id != null && !name.isNullOrBlank())) {
        CourseNotificationContent.Author(id, name, imageUrl)
    } else {
        null
    }

/**
 * The conversation a membership notification is about. The server sends `Group Chat` instead of a name for group
 * chats without a name, so that value or no name at all means a group chat, every other name a channel.
 */
private sealed interface MembershipConversation {
    data class Channel(val name: String) : MembershipConversation
    data object GroupChat : MembershipConversation

    companion object {
        private const val UNNAMED_GROUP_CHAT = "Group Chat"

        fun of(name: String?): MembershipConversation {
            val trimmed = name.nonBlank()
            return if (trimmed == null || trimmed == UNNAMED_GROUP_CHAT) GroupChat else Channel(trimmed)
        }
    }
}

private fun String?.nonBlank(): String? = this?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Builds the row content like the iOS app.
 *
 * @param toPlainText converts the markdown of a message to the plain text a push notification shows.
 * @return null if this version cannot display the notification.
 */
internal fun CourseNotificationDTO.toListContent(
    context: Context,
    toPlainText: (String) -> String
): CourseNotificationContent? {
    val params = parameters
    val links = Links(courseId)
    return when (val type = notificationType) {
        StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.course_notification_list_title_new_message),
            subtitle = params.authorName,
            body = params.postMarkdownContent?.let(toPlainText),
            author = authorOrNull(params.authorId, params.authorName, params.authorImageUrl),
            deeplink = links.conversation(params.channelId)
        )

        StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.course_notification_list_title_new_announcement),
            subtitle = null,
            body = listOfNotNull(params.postTitle?.trim(), params.postMarkdownContent?.let(toPlainText))
                .filter { it.isNotBlank() }
                .joinToString(separator = "\n")
                .ifEmpty { null },
            author = authorOrNull(params.authorId, params.authorName, params.authorImageUrl),
            deeplink = links.conversation(params.channelId)
        )

        ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.course_notification_list_title_new_reply),
            subtitle = params.replyAuthorName,
            body = params.replyMarkdownContent?.let(toPlainText),
            author = authorOrNull(params.replyAuthorId, params.replyAuthorName, params.replyImageUrl),
            deeplink = links.conversation(params.channelId, threadId = params.postId)
        )

        ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.course_notification_list_title_new_mention),
            subtitle = null,
            body = (params.replyMarkdownContent ?: params.postMarkdownContent)?.let(toPlainText),
            author = authorOrNull(
                params.replyAuthorId,
                params.replyAuthorName ?: params.postAuthorName,
                params.replyImageUrl
            ),
            // Only a mention in an answer opens the thread, a mention in a message opens the conversation.
            deeplink = links.conversation(params.channelId, threadId = params.postId.takeIf { params.replyId != null })
        )

        StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION -> membershipContent(
            context = context,
            params = params,
            actor = params.channelModerator,
            channelTitle = R.string.course_notification_list_title_added_to_channel,
            groupChatTitle = R.string.course_notification_list_title_added_to_group_chat,
            channelText = R.string.course_notification_list_text_added_to_channel,
            channelTextWithoutActor = R.string.course_notification_list_text_added_to_channel_without_actor,
            groupChatText = R.string.course_notification_list_text_added_to_group_chat,
            groupChatTextWithoutDetails = R.string.course_notification_list_text_added_to_group_chat_without_details,
            deeplink = links.conversation(params.channelId)
        )

        // The conversation is no longer accessible, so the conversation list of the course is opened.
        StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION -> membershipContent(
            context = context,
            params = params,
            actor = params.channelModerator,
            channelTitle = R.string.course_notification_list_title_removed_from_channel,
            groupChatTitle = R.string.course_notification_list_title_removed_from_group_chat,
            channelText = R.string.course_notification_list_text_removed_from_channel,
            channelTextWithoutActor = R.string.course_notification_list_text_removed_from_channel_without_actor,
            groupChatText = R.string.course_notification_list_text_removed_from_group_chat,
            groupChatTextWithoutDetails = R.string.course_notification_list_text_removed_from_group_chat_without_details,
            deeplink = links.communication()
        )

        StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION -> membershipContent(
            context = context,
            params = params,
            actor = params.deletingUser,
            channelTitle = R.string.course_notification_list_title_channel_deleted,
            groupChatTitle = R.string.course_notification_list_title_group_chat_deleted,
            channelText = R.string.course_notification_list_text_channel_deleted,
            channelTextWithoutActor = R.string.course_notification_list_text_channel_deleted_without_actor,
            groupChatText = R.string.course_notification_list_text_group_chat_deleted,
            groupChatTextWithoutDetails = R.string.course_notification_list_text_group_chat_deleted_without_details,
            deeplink = links.communication()
        )

        is GeneralNotificationType -> generalContent(context, type, params, links)

        UnknownNotificationType -> null
    }
}

private fun CourseNotificationDTO.membershipContent(
    context: Context,
    params: CourseNotificationParameters,
    actor: String?,
    channelTitle: Int,
    groupChatTitle: Int,
    channelText: Int,
    channelTextWithoutActor: Int,
    groupChatText: Int,
    groupChatTextWithoutDetails: Int,
    deeplink: String?
): CourseNotificationContent {
    val actorName = actor.nonBlank()
    return when (val conversation = MembershipConversation.of(params.channelName)) {
        is MembershipConversation.Channel -> CourseNotificationContent(
            title = context.getString(channelTitle),
            subtitle = null,
            body = if (actorName == null) {
                context.getString(channelTextWithoutActor, conversation.name)
            } else {
                context.getString(channelText, conversation.name, actorName)
            },
            author = null,
            deeplink = deeplink
        )

        MembershipConversation.GroupChat -> {
            val course = params.courseTitle.nonBlank()
            CourseNotificationContent(
                title = context.getString(groupChatTitle),
                subtitle = null,
                body = if (course == null || actorName == null) {
                    context.getString(groupChatTextWithoutDetails)
                } else {
                    context.getString(groupChatText, course, actorName)
                },
                author = null,
                deeplink = deeplink
            )
        }
    }
}

private fun generalContent(
    context: Context,
    type: GeneralNotificationType,
    params: CourseNotificationParameters,
    links: Links
): CourseNotificationContent {
    val exerciseTitle = params.exerciseTitle.orEmpty()
    val exerciseType = params.exerciseType.orEmpty()
    val groupTitle = params.groupTitle.orEmpty()
    val sessionDates = params.sessionDates.orEmpty()
    val moderator = params.moderatorName ?: context.getString(R.string.course_notification_list_user_fallback)

    fun content(title: Int, body: String, deeplink: String?, subtitle: String? = null) = CourseNotificationContent(
        title = context.getString(title),
        subtitle = subtitle,
        body = body,
        author = null,
        deeplink = deeplink
    )

    return when (type) {
        GeneralNotificationType.NEW_EXERCISE_NOTIFICATION -> content(
            R.string.course_notification_list_title_exercise_released,
            context.getString(R.string.course_notification_list_text_exercise_released, exerciseTitle),
            links.exercise(params.exerciseId)
        )

        GeneralNotificationType.EXERCISE_OPEN_FOR_PRACTICE_NOTIFICATION -> content(
            R.string.course_notification_list_title_exercise_practice,
            context.getString(R.string.course_notification_list_text_exercise_practice, exerciseTitle),
            links.exercise(params.exerciseId)
        )

        GeneralNotificationType.EXERCISE_ASSESSED_NOTIFICATION -> content(
            R.string.course_notification_list_title_exercise_assessed,
            context.getString(R.string.course_notification_list_text_exercise_assessed, exerciseType, exerciseTitle),
            links.exercise(params.exerciseId, params.examId)
        )

        GeneralNotificationType.EXERCISE_UPDATED_NOTIFICATION -> content(
            R.string.course_notification_list_title_exercise_updated,
            context.getString(R.string.course_notification_list_text_exercise_updated, exerciseTitle),
            links.exercise(params.exerciseId, params.examId)
        )

        // Like the iOS app, this opens the exercise and not the quiz participation.
        GeneralNotificationType.QUIZ_EXERCISE_STARTED_NOTIFICATION -> content(
            R.string.course_notification_list_title_quiz_started,
            context.getString(R.string.course_notification_list_text_quiz_started, exerciseTitle),
            links.exercise(params.exerciseId)
        )

        GeneralNotificationType.ATTACHMENT_CHANGED_NOTIFICATION -> content(
            R.string.course_notification_list_title_attachment_changed,
            context.getString(
                R.string.course_notification_list_text_attachment_changed,
                params.attachmentName ?: context.getString(R.string.course_notification_list_attachment_fallback)
            ),
            // The same precedence as the server: the exercise, else the lecture, else the course.
            if (params.exerciseId != null) links.exercise(params.exerciseId) else links.lecture(params.lectureId),
            subtitle = params.exerciseOrLectureName
        )

        GeneralNotificationType.NEW_MANUAL_FEEDBACK_REQUEST_NOTIFICATION -> content(
            R.string.course_notification_list_title_manual_feedback_request,
            context.getString(R.string.course_notification_list_text_manual_feedback_request, exerciseTitle),
            links.exercise(params.exerciseId, params.examId)
        )

        GeneralNotificationType.DUPLICATE_TEST_CASE_NOTIFICATION -> content(
            R.string.course_notification_list_title_duplicate_test_case,
            context.getString(R.string.course_notification_list_text_duplicate_test_case, exerciseTitle),
            links.exerciseOrCourse(params.exerciseId, params.examId)
        )

        GeneralNotificationType.NEW_CPC_PLAGIARISM_CASE_NOTIFICATION -> content(
            R.string.course_notification_list_title_new_similarity,
            context.getString(R.string.course_notification_list_text_new_similarity, exerciseType, exerciseTitle),
            links.exerciseOrCourse(params.exerciseId, params.examId)
        )

        GeneralNotificationType.NEW_PLAGIARISM_CASE_NOTIFICATION -> content(
            R.string.course_notification_list_title_new_plagiarism_case,
            context.getString(R.string.course_notification_list_text_new_plagiarism_case, exerciseType, exerciseTitle),
            links.exerciseOrCourse(params.exerciseId, params.examId)
        )

        GeneralNotificationType.PLAGIARISM_CASE_VERDICT_NOTIFICATION -> content(
            R.string.course_notification_list_title_plagiarism_case_verdict,
            context.getString(R.string.course_notification_list_text_plagiarism_case_verdict, exerciseType, exerciseTitle),
            links.exerciseOrCourse(params.exerciseId, params.examId)
        )

        GeneralNotificationType.PROGRAMMING_BUILD_RUN_UPDATE_NOTIFICATION -> content(
            R.string.course_notification_list_title_build_update,
            context.getString(R.string.course_notification_list_text_build_update, exerciseTitle),
            links.exerciseOrCourse(params.exerciseId, params.examId)
        )

        GeneralNotificationType.PROGRAMMING_TEST_CASES_CHANGED_NOTIFICATION -> content(
            R.string.course_notification_list_title_test_cases_changed,
            context.getString(
                R.string.course_notification_list_text_test_cases_changed,
                params.courseTitle.orEmpty(),
                exerciseTitle
            ),
            links.exerciseOrCourse(params.exerciseId, params.examId)
        )

        GeneralNotificationType.TUTORIAL_GROUP_ASSIGNED_NOTIFICATION -> content(
            R.string.course_notification_list_title_tutorial_group_assigned,
            context.getString(
                R.string.course_notification_list_text_tutorial_group_assigned,
                groupTitle,
                params.moderatorName.orEmpty()
            ),
            links.course()
        )

        GeneralNotificationType.TUTORIAL_GROUP_UNASSIGNED_NOTIFICATION -> content(
            R.string.course_notification_list_title_tutorial_group_unassigned,
            context.getString(R.string.course_notification_list_text_tutorial_group_unassigned, groupTitle, moderator),
            links.course()
        )

        GeneralNotificationType.REGISTERED_TO_TUTORIAL_GROUP_NOTIFICATION -> content(
            R.string.course_notification_list_title_tutorial_group_registered,
            context.getString(R.string.course_notification_list_text_tutorial_group_registered, groupTitle, moderator),
            links.course()
        )

        GeneralNotificationType.DEREGISTERED_FROM_TUTORIAL_GROUP_NOTIFICATION -> content(
            R.string.course_notification_list_title_tutorial_group_deregistered,
            context.getString(R.string.course_notification_list_text_tutorial_group_deregistered, groupTitle, moderator),
            links.course()
        )

        GeneralNotificationType.TUTORIAL_GROUP_DELETED_NOTIFICATION -> content(
            R.string.course_notification_list_title_tutorial_group_deleted,
            context.getString(R.string.course_notification_list_text_tutorial_group_deleted, groupTitle),
            links.course()
        )

        GeneralNotificationType.TUTORIAL_GROUP_SESSION_CANCELLED_NOTIFICATION -> {
            val reason = params.notificationText.nonBlank()
            content(
                R.string.course_notification_list_title_tutorial_group_session_cancelled,
                if (reason == null) {
                    context.getString(
                        R.string.course_notification_list_text_tutorial_group_session_cancelled_without_reason,
                        groupTitle,
                        sessionDates
                    )
                } else {
                    context.getString(
                        R.string.course_notification_list_text_tutorial_group_session_cancelled,
                        groupTitle,
                        sessionDates,
                        reason
                    )
                },
                links.course()
            )
        }

        GeneralNotificationType.TUTORIAL_GROUP_SESSION_REACTIVATED_NOTIFICATION -> content(
            R.string.course_notification_list_title_tutorial_group_session_reactivated,
            context.getString(R.string.course_notification_list_text_tutorial_group_session_reactivated, groupTitle, sessionDates),
            links.course()
        )

        // The name of Iris is the same in every language.
        GeneralNotificationType.IRIS_RESPONSE_NOTIFICATION -> CourseNotificationContent(
            title = "Iris",
            subtitle = params.chatTitle,
            body = params.messagePreview,
            author = null,
            deeplink = links.iris(params.sessionId)
        )
    }
}

/**
 * The in-app links of the targets the iOS app opens. Without a conversation there is no target, like the iOS paths
 * that are nil then.
 */
private class Links(private val courseId: Long) {

    fun course(): String = CourseDeeplinks.ToCourse.inAppLink(courseId)

    fun communication(): String = CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId)

    /**
     * The conversation, or the thread of [threadId] in it.
     */
    fun conversation(conversationId: Long?, threadId: Long? = null): String? {
        if (conversationId == null) return null
        return if (threadId != null) {
            CommunicationDeeplinks.ToPostById.inAppLink(courseId, conversationId, threadId)
        } else {
            CommunicationDeeplinks.ToCourseCommunication.inAppLink(courseId, conversationId)
        }
    }

    /**
     * The exercise, or the exercises of the course without one. An exercise of an exam opens the course, as the app
     * cannot open it.
     */
    fun exercise(exerciseId: Long?, examId: Long? = null): String {
        return if (examId != null) {
            course()
        } else if (exerciseId != null) {
            ExerciseDeeplinks.ToExercise.inAppLink(courseId, exerciseId)
        } else {
            ExerciseDeeplinks.ToExerciseOverview.inAppLink(courseId)
        }
    }

    /**
     * The exercise, or the course when there is no exercise or the exercise belongs to an exam, which the app
     * cannot open.
     */
    fun exerciseOrCourse(exerciseId: Long?, examId: Long?): String =
        if (exerciseId != null && examId == null) exercise(exerciseId) else course()

    fun iris(sessionId: Long?): String =
        if (sessionId != null) IrisDeeplinks.ToIris.inAppLink(courseId, sessionId) else course()

    fun lecture(lectureId: Long?): String {
        return if (lectureId != null) LectureDeeplinks.ToLecture.inAppLink(courseId, lectureId) else course()
    }
}
