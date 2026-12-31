package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.IconCompat
import de.tum.informatics.www1.artemis.native_app.core.ui.material.colors.CourseColors
import de.tum.informatics.www1.artemis.native_app.feature.push.R
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.CommunicationNotificationConversationType
import de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model.PushCommunicationEntity
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.ChannelManagementNotificationKey
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.StandalonePostCommunicationNotificationType

/**
 * The large icon of a conversation, which tells the kinds of conversations apart at a glance: a megaphone for an
 * announcement, "#" for a channel, a group for a group chat and the other person for a one-to-one chat. The senders of
 * an announcement, a channel or a group chat show their avatars next to their messages.
 */
internal object ConversationIcon {

    private const val SYMBOL_TEXT_SIZE_RATIO = 0.5f

    /**
     * @param communication the communication of the conversation, for a thread its stored conversation if there is one.
     */
    fun of(
        context: Context,
        communication: PushCommunicationEntity,
        participants: ConversationParticipants
    ): IconCompat {
        val color = CourseColors.artemisDefaultColor.toArgb()
        if (communication.notificationType == StandalonePostCommunicationNotificationType.NEW_ANNOUNCEMENT_NOTIFICATION) {
            return InitialsIcon.drawable(context, R.drawable.baseline_campaign_24, color)
        }
        // The push of a channel event carries no conversation type, the event is always about a channel.
        val conversationType = communication.conversationType
            ?: CommunicationNotificationConversationType.CHANNEL.takeIf {
                ChannelManagementNotificationKey.isChannelManagement(communication.notificationType)
            }
        return when (conversationType) {
            CommunicationNotificationConversationType.CHANNEL -> InitialsIcon.text("#", color, SYMBOL_TEXT_SIZE_RATIO)
            CommunicationNotificationConversationType.GROUP_CHAT ->
                InitialsIcon.drawable(context, R.drawable.baseline_group_24, color)

            CommunicationNotificationConversationType.ONE_TO_ONE_CHAT,
            null -> participants.icon
        }
    }

    /**
     * The launcher icon in color, the white glyph of the status bar would be a blank circle in the shade. The glyph
     * is only left for a host without launcher icon, e.g. the tests of this library.
     */
    fun appIcon(context: Context): IconCompat {
        val launcherIcon = context.applicationInfo.icon
        val resId = if (launcherIcon != 0) launcherIcon else R.drawable.push_notification_icon
        return IconCompat.createWithResource(context, resId)
    }
}
