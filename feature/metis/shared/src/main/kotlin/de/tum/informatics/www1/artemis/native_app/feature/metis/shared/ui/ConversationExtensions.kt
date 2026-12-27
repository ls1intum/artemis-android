package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import de.tum.informatics.www1.artemis.native_app.core.model.account.BaseAccount
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat

private const val MAX_MEMBERS_IN_GROUP_CHAT_TITLE = 2

val Conversation.humanReadableName: String
    get() = when(this) {
        is ChannelChat -> name
        is GroupChat -> humanReadableTitle
        is OneToOneChat -> humanReadableTitle
    }

/** The name of the chat, or the names of all other members if it has none. */
val GroupChat.humanReadableTitle: String
    get() {
        return name?.takeIf { it.isNotEmpty() } ?: otherMembers.joinToString { it.humanReadableName }
    }

private val GroupChat.otherMembers: List<ConversationUser>
    get() = members.filterNot { it.isRequestingUser }

val OneToOneChat.humanReadableTitle: String
    get() {
        return partner?.humanReadableName.orEmpty()
    }

/**
 * Like [humanReadableName], but returns [unknownUserName] for a one-to-one chat whose title is
 * blank, e.g. because its partner is missing.
 */
fun Conversation.humanReadableNameOr(unknownUserName: String): String {
    val name = humanReadableName
    return if (this is OneToOneChat && name.isBlank()) unknownUserName else name
}

/**
 * [humanReadableName] with the localized "unknown user" fallback of [humanReadableNameOr].
 * A group chat without a name is shortened to the first two of its other members, as on iOS.
 */
fun Conversation.localizedHumanReadableName(resources: Resources): String {
    if (this is GroupChat && name.isNullOrEmpty()) {
        val otherMembers = otherMembers
        if (otherMembers.isEmpty()) return resources.getString(R.string.conversation_only_you)

        val remaining = otherMembers.size - MAX_MEMBERS_IN_GROUP_CHAT_TITLE
        if (remaining > 0) {
            val shownMembers = otherMembers.take(MAX_MEMBERS_IN_GROUP_CHAT_TITLE).joinToString { it.humanReadableName }
            return resources.getQuantityString(R.plurals.conversation_and_others, remaining, shownMembers, remaining)
        }
    }

    return humanReadableNameOr(resources.getString(R.string.conversation_unknown_user))
}

@Composable
fun Conversation.localizedHumanReadableName(): String =
    localizedHumanReadableName(LocalResources.current)

val BaseAccount.humanReadableName: String
    get() {
        return name ?: "$firstName $lastName"
    }
