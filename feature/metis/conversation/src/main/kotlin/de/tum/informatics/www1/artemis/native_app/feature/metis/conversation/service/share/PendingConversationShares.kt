package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * Text and images shared from another app to a conversation, until the conversation appends them to its draft. Nothing
 * is ever sent on its own, the user sends the draft. Kept in memory only, so that shared content never outlives the
 * process and never reaches the disk before the user saw it in the composer.
 */
class PendingConversationShares {

    data class Key(
        val serverHost: String,
        val courseId: Long,
        val conversationId: Long
    )

    /**
     * One share.
     * @param text empty if only an image was shared.
     * @param image the image of the other app, readable while the activity that received the share exists.
     * @param serverUrl the server and [username] the account that were signed in when the content was shared. The
     * conversation only takes the content while the same account is signed in.
     */
    data class Entry(
        val text: String,
        val image: Uri?,
        val serverUrl: String,
        val username: String
    )

    private val _entries = MutableStateFlow<Map<Key, List<Entry>>>(emptyMap())

    /**
     * The waiting shares, in the order in which their destinations were first shared to.
     */
    val entries: StateFlow<Map<Key, List<Entry>>> = _entries.asStateFlow()

    /**
     * Adds a share for the conversation behind the ones that still wait for the same conversation and account. At most
     * [MAX_SHARES_PER_DESTINATION] wait, further ones are ignored.
     */
    fun add(key: Key, text: String, serverUrl: String, username: String, image: Uri? = null) {
        val entry = Entry(truncate(text, MAX_TEXT_LENGTH), image, serverUrl, username)
        _entries.update { entries ->
            val waiting = entries[key].orEmpty().filter { it.serverUrl == serverUrl && it.username == username }
            // A destination keeps its place, the destinations shared to first are dropped first.
            val updated = entries + (key to (waiting + entry).take(MAX_SHARES_PER_DESTINATION))
            updated.entries.toList().takeLast(MAX_DESTINATIONS).associate { it.key to it.value }
        }
    }

    /**
     * Removes and returns the first share waiting for the conversation, so that only one taker gets it.
     */
    fun take(key: Key): Entry? = _entries.getAndUpdate { entries ->
        val remaining = entries[key].orEmpty().drop(1)
        if (remaining.isEmpty()) entries - key else entries + (key to remaining)
    }[key]?.first()

    /**
     * Drops all waiting shares, e.g. when the account signs out or the server changes.
     */
    fun clear() {
        _entries.value = emptyMap()
    }

    companion object {
        /**
         * The longest text that is taken from a share, and the longest draft that a share may grow.
         */
        const val MAX_TEXT_LENGTH = 5000

        private const val SEPARATOR = "\n\n"

        private const val MAX_DESTINATIONS = 3

        private const val MAX_SHARES_PER_DESTINATION = 5

        /**
         * Appends [text] to [draft], separated by an empty line from a draft that is not blank. The result is at most
         * [MAX_TEXT_LENGTH] chars long, only [text] is cut for that.
         * @return null if no char of [text] fits.
         */
        fun appendToDraft(draft: String, text: String): String? {
            val separator = if (draft.isBlank()) "" else SEPARATOR
            val appended = truncate(text, MAX_TEXT_LENGTH - draft.length - separator.length)
            if (appended.isEmpty()) return null
            return draft + separator + appended
        }

        /**
         * Appends [markdown] like [appendToDraft], but never cuts it, half of an image link would be of no use.
         * @return null if [markdown] does not fit as a whole.
         */
        fun appendWholeToDraft(draft: String, markdown: String): String? =
            appendToDraft(draft, markdown)?.takeIf { it.endsWith(markdown) }

        /**
         * Cuts [text] to at most [maxLength] chars without splitting a surrogate pair, which would leave half of a
         * character, e.g. of an emoji.
         */
        fun truncate(text: String, maxLength: Int): String {
            if (text.length <= maxLength) return text
            if (maxLength <= 0) return ""
            val end = if (Character.isHighSurrogate(text[maxLength - 1]) && Character.isLowSurrogate(text[maxLength])) {
                maxLength - 1
            } else {
                maxLength
            }
            return text.substring(0, end)
        }
    }
}
