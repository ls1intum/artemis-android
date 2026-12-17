package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions

import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat

data class PostActionFlags(
    val isAbleToPin: Boolean,
    val isAtLeastTutorInCourse: Boolean,
    val hasModerationRights: Boolean
)

/**
 * Whether the server lets the user delete posts written by others in [conversation]: only in channels,
 * for channel moderators and for users with channel moderation rights (course instructors).
 * In group chats and one-to-one chats only the author may delete a post, the group creator included.
 */
internal fun canDeleteOtherUsersPosts(conversation: Conversation): Boolean = when (conversation) {
    is ChannelChat -> conversation.hasChannelModerationRights || conversation.isChannelModerator
    is GroupChat -> false
    is OneToOneChat -> false
}
