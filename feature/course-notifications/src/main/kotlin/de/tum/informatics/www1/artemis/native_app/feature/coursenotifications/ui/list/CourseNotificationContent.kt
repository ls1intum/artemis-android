package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.ui.list

import android.content.Context
import de.tum.informatics.www1.artemis.native_app.feature.push.ArtemisNotificationBuilder
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTOExtractor
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.GeneralNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ReplyPostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.UnknownNotificationType

/**
 * What a row of the notification list shows, like the iOS app: a title, an optional subtitle and an optional body,
 * with the author of a message as icon.
 */
internal data class CourseNotificationContent(
    val title: String,
    val subtitle: String?,
    val body: String?,
    val author: Author?
) {
    data class Author(
        val id: Long,
        val name: String,
        val imageUrl: String?
    )
}

/**
 * The author is only shown when a profile picture or the initials can be drawn, like in the iOS app.
 * A mention in a post carries no author id, so it shows no icon.
 */
private fun authorOrNull(id: Long?, name: String?, imageUrl: String?): CourseNotificationContent.Author? =
    if (id != null && !name.isNullOrBlank()) CourseNotificationContent.Author(id, name, imageUrl) else null

/**
 * Builds the row content from the texts the push notifications use.
 *
 * @param toPlainText converts the markdown of a message to the text a push notification shows.
 * @return null if this version cannot display the notification.
 */
internal fun CourseNotificationDTO.toListContent(
    context: Context,
    toPlainText: (String) -> String
): CourseNotificationContent? {
    val params = parameters
    return when (val type = notificationType) {
        StandalonePostCommunicationNotificationType.NEW_POST_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.push_notification_title_newMessage),
            subtitle = params.authorName,
            body = params.postMarkdownContent?.let(toPlainText),
            author = authorOrNull(params.authorId, params.authorName, params.authorImageUrl)
        )

        StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.push_notification_title_newAnnouncement),
            subtitle = null,
            body = listOfNotNull(params.postTitle?.trim(), params.postMarkdownContent?.let(toPlainText))
                .filter { it.isNotBlank() }
                .joinToString(separator = "\n")
                .ifEmpty { null },
            author = authorOrNull(params.authorId, params.authorName, params.authorImageUrl)
        )

        ReplyPostCommunicationNotificationType.NEW_ANSWER_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.push_notification_title_newReply),
            subtitle = params.replyAuthorName,
            body = params.replyMarkdownContent?.let(toPlainText),
            author = authorOrNull(params.replyAuthorId, params.replyAuthorName, params.replyImageUrl)
        )

        ReplyPostCommunicationNotificationType.NEW_MENTION_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.push_notification_title_newMention),
            subtitle = null,
            body = (params.replyMarkdownContent ?: params.postMarkdownContent)?.let(toPlainText),
            author = authorOrNull(
                params.replyAuthorId,
                params.replyAuthorName ?: params.postAuthorName,
                params.replyImageUrl
            )
        )

        StandalonePostCommunicationNotificationType.ADDED_TO_CHANNEL_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.push_notification_title_addChannel),
            subtitle = null,
            body = context.getString(R.string.push_notification_text_added_to_conversation, params.channelName.orEmpty()),
            author = null
        )

        StandalonePostCommunicationNotificationType.REMOVED_FROM_CHANNEL_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.push_notification_title_removeChannel),
            subtitle = null,
            body = context.getString(R.string.push_notification_text_removed_from_conversation, params.channelName.orEmpty()),
            author = null
        )

        StandalonePostCommunicationNotificationType.CHANNEL_DELETED_NOTIFICATION -> CourseNotificationContent(
            title = context.getString(R.string.push_notification_title_deleteChannel),
            subtitle = null,
            body = context.getString(R.string.push_notification_text_conversation_deleted, params.channelName.orEmpty()),
            author = null
        )

        is GeneralNotificationType -> {
            val content = ArtemisNotificationBuilder.generateNotificationContent(
                context,
                type,
                CourseNotificationDTOExtractor.extractNotificationPlaceholders(this)
            )
            CourseNotificationContent(
                title = content.title,
                subtitle = null,
                body = content.body,
                author = null
            )
        }

        UnknownNotificationType -> null
    }
}
