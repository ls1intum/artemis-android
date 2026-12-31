package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.tum.informatics.www1.artemis.native_app.core.ui.LocalArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.ShareText
import de.tum.informatics.www1.artemis.native_app.core.ui.collectArtemisContextAsState
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ServerFileShare
import de.tum.informatics.www1.artemis.native_app.core.ui.share.ShareNotice
import de.tum.informatics.www1.artemis.native_app.core.ui.share.rememberShareWithNotice
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.R
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.post.post_actions.MessageFile
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContext
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.authTokenOrEmptyString
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Whether only the members of the conversation can see it, so that sharing out of it needs a confirmation.
 */
internal val Conversation.isPrivate: Boolean
    get() = when (this) {
        is OneToOneChat -> true
        is GroupChat -> true
        is ChannelChat -> !isPublic
    }

/**
 * The notice for content of the conversation. A conversation that is not loaded yet, null, counts as private.
 */
internal fun shareNoticeOfConversation(isConversationPrivate: Boolean?): ShareNotice =
    if (isConversationPrivate ?: true) ShareNotice.PRIVATE_CONVERSATION else ShareNotice.NONE

/**
 * Shares the content of messages out of the app, after the user confirmed the notice for it.
 */
internal class MessageShare(
    val shareText: (text: String, subject: String?) -> Unit,
    val shareFile: (file: MessageFile) -> Unit
)

/** What a share belongs to. When it changes, an open dialog and a running download are dropped. */
private data class MessageShareKey(
    val serverUrl: String,
    val loginName: String?,
    val courseId: Long,
    val conversationId: Long,
    val threadPostId: String?
)

private class FileDownload {
    var job: Job? = null
}

/**
 * Call it outside of surfaces that dismiss themselves before the share runs and outside of lazy list items, see
 * [rememberShareWithNotice]. Only one file is downloaded at a time.
 *
 * @param threadPostId the post of the thread, null in the chat list.
 */
@Composable
internal fun rememberMessageShare(
    isConversationPrivate: Boolean?,
    courseId: Long,
    conversationId: Long,
    threadPostId: String?
): MessageShare {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val coroutineScope = rememberCoroutineScope()
    val artemisContext by LocalArtemisContextProvider.current.collectArtemisContextAsState()
    val key = MessageShareKey(
        serverUrl = artemisContext.serverUrl,
        loginName = (artemisContext as? ArtemisContext.LoggedIn)?.loginName,
        courseId = courseId,
        conversationId = conversationId,
        threadPostId = threadPostId
    )
    val conversationNotice = shareNoticeOfConversation(isConversationPrivate)
    val shareWithNotice = rememberShareWithNotice(key)

    val download = remember(key) { FileDownload() }
    DisposableEffect(download) {
        onDispose { download.job?.cancel() }
    }

    return remember(key, conversationNotice, context, lifecycle, artemisContext, coroutineScope) {
        MessageShare(
            shareText = { text, subject ->
                shareWithNotice(conversationNotice) { ShareText.share(context, text, subject) }
            },
            shareFile = { messageFile ->
                shareWithNotice(messageFile.file.shareNotice(conversationNotice)) {
                    if (download.job?.isActive != true) {
                        // On the main thread, so that no change can come between the last check and the share sheet
                        download.job = coroutineScope.launch(Dispatchers.Main.immediate) {
                            shareFile(context, lifecycle, messageFile, artemisContext)
                        }
                    }
                }
            }
        )
    }
}

private suspend fun shareFile(context: Context, lifecycle: Lifecycle, messageFile: MessageFile, artemisContext: ArtemisContext) {
    Toast.makeText(context, R.string.post_file_share_preparing, Toast.LENGTH_SHORT).show()
    try {
        ServerFileShare.share(
            context = context,
            lifecycle = lifecycle,
            file = messageFile.file,
            name = messageFile.name,
            serverUrl = artemisContext.serverUrl,
            authToken = artemisContext.authTokenOrEmptyString
        )
    } catch (error: CancellationException) {
        throw error
    } catch (_: Exception) {
        Toast.makeText(context, R.string.post_file_share_error, Toast.LENGTH_LONG).show()
    }
}
