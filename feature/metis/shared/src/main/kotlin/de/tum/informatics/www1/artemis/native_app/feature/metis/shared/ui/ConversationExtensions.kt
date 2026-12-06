package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.model.account.BaseAccount
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat

val Conversation.humanReadableName: String
    get() = when(this) {
        is ChannelChat -> name
        is GroupChat -> humanReadableTitle
        is OneToOneChat -> humanReadableTitle
    }

val GroupChat.humanReadableTitle: String
    get() {
        return name ?: members.joinToString { it.humanReadableName }
    }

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
 */
@Composable
fun Conversation.localizedHumanReadableName(): String =
    humanReadableNameOr(stringResource(R.string.conversation_unknown_user))

val BaseAccount.humanReadableName: String
    get() {
        return name ?: "$firstName $lastName"
    }
