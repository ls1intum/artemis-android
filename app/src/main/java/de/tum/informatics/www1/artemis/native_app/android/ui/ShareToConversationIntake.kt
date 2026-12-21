package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Takes text, an image or a PDF that another app shares to the shortcut of a conversation, see res/xml/shortcuts.xml.
 * The conversation appends the content to its draft, nothing is sent on its own.
 *
 * Any app can send a share to the exported activity, with whatever extras, clip data and data it likes. A share is
 * therefore never handled as it is: it is replaced with an intent that the app builds itself, so that nothing else of
 * it reaches the deep link handling, the notification taps or the login.
 */
internal class ShareToConversationIntake(
    private val accountService: AccountService,
    private val serverConfigurationService: ServerConfigurationService,
    private val pendingConversationShares: PendingConversationShares
) {

    internal data class Share(
        val courseId: Long,
        val conversationId: Long,
        val text: String,
        val image: Uri?
    )

    /**
     * @param isRecreated whether the activity is recreated, the system then delivers the share it was started with
     * again, whose content was taken already.
     * @return [intent] itself if it is no share. A share to a conversation of the signed in account becomes the deep link
     * to the conversation, any other share opens the app.
     */
    fun sanitise(context: Context, intent: Intent, isRecreated: Boolean): Intent {
        if (intent.action != Intent.ACTION_SEND) return intent

        val (authentication, serverUrl) = runBlocking {
            accountService.authenticationData.first() to serverConfigurationService.serverUrl.first()
        }
        val openApp = Intent(context, MainActivity::class.java)
        val signedIn = authentication as? AccountService.AuthenticationData.LoggedIn ?: return openApp
        val share = parse(context, intent, notificationAccountScope(signedIn.username, serverUrl)) ?: return openApp

        // A launch from the recents delivers the share again as well.
        val isRedelivered = isRecreated || intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        if (!isRedelivered) {
            val serverHost = runBlocking { serverConfigurationService.host.first() }
            pendingConversationShares.add(
                key = PendingConversationShares.Key(serverHost, share.courseId, share.conversationId),
                text = share.text,
                serverUrl = serverUrl,
                username = signedIn.username,
                image = share.image
            )
        }

        val deepLink = CommunicationDeeplinks.ToCourseCommunication.inAppLink(share.courseId, share.conversationId)
        return Intent(Intent.ACTION_VIEW, deepLink.toUri()).setClass(context, MainActivity::class.java)
    }

    companion object {
        private const val TEXT_MIME_TYPE = "text/plain"

        /**
         * The types offered to other apps in the manifest and in res/xml/shortcuts.xml: text and the files that the
         * server accepts in a conversation.
         */
        internal val SHARE_MIME_TYPES = setOf(TEXT_MIME_TYPE, "image/png", "image/jpeg", "image/gif", "application/pdf")

        /**
         * Never offered, but the type of an app that does not say which file it shares, e.g. an image and a PDF at
         * once. The type only routes the share, the conversation checks the content itself.
         */
        private val SHARE_WILDCARD_TYPES = setOf("image/*", "application/*", "*/*")

        private const val MAX_SHORTCUT_ID_LENGTH = 128

        /**
         * The id of a conversation shortcut: the account scope, the course id and the conversation id.
         */
        private val SHORTCUT_ID = Regex("^conversation-([0-9a-f]{16})-([1-9][0-9]{0,18})-([1-9][0-9]{0,18})$")

        /**
         * @param accountScope the scope of the signed in account, a share to the shortcut of another account or
         * server is rejected.
         * @return the share, null if the intent is no valid share of text or a file to a conversation of the account.
         */
        fun parse(context: Context, intent: Intent, accountScope: String): Share? {
            if (intent.action != Intent.ACTION_SEND) return null
            val mimeType = Intent.normalizeMimeType(intent.type)
            val isFile = mimeType != TEXT_MIME_TYPE && (mimeType in SHARE_MIME_TYPES || mimeType in SHARE_WILDCARD_TYPES)
            if (!isFile && mimeType != TEXT_MIME_TYPE) return null

            // Reading the extras of another app unparcels them, which fails for a malformed or unknown parcelable.
            val (sharedText, shortcutId, stream) = try {
                Triple(
                    intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
                    intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID),
                    if (isFile) IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java) else null
                )
            } catch (_: RuntimeException) {
                return null
            }

            // Null as well if the id is no string.
            if (shortcutId == null || shortcutId.length > MAX_SHORTCUT_ID_LENGTH) return null
            val match = SHORTCUT_ID.matchEntire(shortcutId) ?: return null
            if (match.groupValues[1] != accountScope) return null
            val courseId = match.groupValues[2].toLongOrNull() ?: return null
            val conversationId = match.groupValues[3].toLongOrNull() ?: return null

            val text = sharedText?.toString()?.trim().orEmpty()
            val image = stream?.takeIf { isContentOfOtherApp(context, it) }
            val isMissing = if (isFile) image == null else text.isEmpty()
            if (isMissing) return null

            return Share(
                courseId = courseId,
                conversationId = conversationId,
                text = PendingConversationShares.truncate(text, PendingConversationShares.MAX_TEXT_LENGTH),
                image = image
            )
        }

        /**
         * Artemis can read its own files, a share must not make it upload them. That rules out file URIs and its own
         * content providers.
         */
        private fun isContentOfOtherApp(context: Context, uri: Uri): Boolean {
            if (uri.scheme != ContentResolver.SCHEME_CONTENT) return false
            // The authority may name a user of the device, e.g. 10@media.
            val authority = uri.authority?.substringAfterLast('@')
            if (authority.isNullOrBlank()) return false
            return context.packageManager.resolveContentProvider(authority, 0)?.packageName != context.packageName
        }
    }
}
