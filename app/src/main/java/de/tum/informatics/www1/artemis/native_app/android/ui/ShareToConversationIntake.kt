package de.tum.informatics.www1.artemis.native_app.android.ui

import android.content.Context
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Parcelable
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.LoginSession
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.ui.deeplinks.CommunicationDeeplinks
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share.PendingConversationShares
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.util.notificationAccountScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Takes text, images or PDFs that another app shares to the shortcut of a conversation, see res/xml/shortcuts.xml.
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
        val files: List<Uri>
    )

    /**
     * @param isRecreated whether the activity is recreated, the system then delivers the share it was started with
     * again, whose content was taken already.
     * @return [intent] itself if it is no share. A share to a conversation of the signed in account becomes the deep link
     * to the conversation, any other share opens the app.
     */
    fun sanitise(context: Context, intent: Intent, isRecreated: Boolean): Intent {
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return intent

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
                session = LoginSession.of(signedIn.authToken),
                files = share.files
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
         * @return the share, null if the intent is no valid share of text or files to a conversation of the account.
         */
        fun parse(context: Context, intent: Intent, accountScope: String): Share? {
            val isMultiple = intent.action == Intent.ACTION_SEND_MULTIPLE
            if (intent.action != Intent.ACTION_SEND && !isMultiple) return null
            val mimeType = Intent.normalizeMimeType(intent.type)
            val isFile = mimeType != TEXT_MIME_TYPE && (mimeType in SHARE_MIME_TYPES || mimeType in SHARE_WILDCARD_TYPES)
            if (!isFile && mimeType != TEXT_MIME_TYPE) return null

            // Reading the extras of another app unparcels them, which fails for a malformed or unknown parcelable. A list
            // with an element of the wrong type fails in the same way.
            val (sharedText, shortcutId, streams) = try {
                Triple(
                    if (isMultiple) readTexts(intent) else intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
                    intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID),
                    when {
                        !isFile -> emptyList()
                        isMultiple -> readStreams(intent)
                        else -> listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                    }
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
            // No app shares its own content along with that of Artemis or the disk, one such file rejects the share.
            if (!streams.all { isContentOfOtherApp(context, it) }) return null
            val isMissing = if (isFile) streams.isEmpty() else text.isEmpty()
            if (isMissing) return null

            return Share(
                courseId = courseId,
                conversationId = conversationId,
                text = PendingConversationShares.truncate(text, PendingConversationShares.MAX_TEXT_LENGTH),
                files = streams
            )
        }

        /**
         * All files of the share in their order, the queue removes duplicates and keeps the first ones.
         * @throws IllegalArgumentException if an element is no URI, the typed getter does not check the elements on
         * every version.
         */
        private fun readStreams(intent: Intent): List<Uri> {
            // A value that is no list is read as null.
            val streams: List<Any?> =
                IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Parcelable::class.java) ?: return emptyList()
            return streams.map { stream ->
                require(stream is Uri)
                stream
            }
        }

        /**
         * The text of the share, or its texts separated by empty lines if it has one per file.
         * @throws IllegalArgumentException if an element of the texts is no text.
         */
        private fun readTexts(intent: Intent): CharSequence? {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let { return it }
            val texts: List<Any?> = intent.getCharSequenceArrayListExtra(Intent.EXTRA_TEXT) ?: return null
            return texts
                .map { text ->
                    require(text is CharSequence)
                    text.trim()
                }
                .filter { it.isNotEmpty() }
                .joinToString(separator = "\n\n")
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
