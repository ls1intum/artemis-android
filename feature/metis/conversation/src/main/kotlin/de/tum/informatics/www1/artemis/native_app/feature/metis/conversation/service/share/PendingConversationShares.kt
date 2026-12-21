package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update

/**
 * Text and files shared from another app to a conversation, until the conversation appends them to its draft. Nothing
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
     * @param text empty if only files were shared.
     * @param files the images and PDFs of the other app in the order of the share, readable while the activity that
     * received the share exists. Empty if only text was shared.
     * @param isCut whether the share named more distinct files than [MAX_FILES_PER_SHARE], of which only the first are
     * kept.
     * @param serverUrl the server, [username] the account and [session] the login that were signed in when the content
     * was shared. The conversation only takes the content while the same login is signed in.
     * @param generation the generation of the queue that the share was added in, see [isCurrentGeneration].
     */
    data class Entry(
        val text: String,
        val files: List<Uri>,
        val isCut: Boolean,
        val serverUrl: String,
        val username: String,
        val session: String,
        val generation: Long
    )

    /**
     * @param generation raised by every [clear], so that a share taken before it is recognised afterwards.
     * @param entries the waiting shares, in the order in which their destinations were first shared to.
     */
    data class State(
        val generation: Long,
        val entries: Map<Key, List<Entry>>
    )

    private val _state = MutableStateFlow(State(0, emptyMap()))

    /**
     * The waiting shares and the generation, in one value, so that the two never get out of step.
     */
    val state: StateFlow<State> = _state.asStateFlow()

    /**
     * Adds a share for the conversation behind the ones that still wait for the same conversation and login. At most
     * [MAX_SHARES_PER_DESTINATION] wait, further ones are ignored. Of [files], duplicates are removed and the first
     * [MAX_FILES_PER_SHARE] kept.
     */
    fun add(key: Key, text: String, serverUrl: String, username: String, session: String, files: List<Uri> = emptyList()) {
        val distinctFiles = files.distinct()
        val keptFiles = distinctFiles.take(MAX_FILES_PER_SHARE)
        val isCut = distinctFiles.size > keptFiles.size
        _state.update { state ->
            // Stamped in the same update, so that a share added after a clear is never of the generation before it.
            val entry = Entry(truncate(text, MAX_TEXT_LENGTH), keptFiles, isCut, serverUrl, username, session, state.generation)
            val waiting = state.entries[key].orEmpty().filter {
                it.serverUrl == serverUrl && it.username == username && it.session == session
            }
            // A destination keeps its place, the destinations shared to first are dropped first.
            val updated = state.entries + (key to (waiting + entry).take(MAX_SHARES_PER_DESTINATION))
            state.copy(entries = updated.entries.toList().takeLast(MAX_DESTINATIONS).associate { it.key to it.value })
        }
    }

    /**
     * Removes and returns the first share waiting for the conversation, so that only one taker gets it.
     */
    fun take(key: Key): Entry? = _state.getAndUpdate { state ->
        val remaining = state.entries[key].orEmpty().drop(1)
        state.copy(entries = if (remaining.isEmpty()) state.entries - key else state.entries + (key to remaining))
    }.entries[key]?.first()

    /**
     * Drops all waiting shares and starts a new generation, e.g. when the account signs out or the server changes.
     */
    fun clear() {
        _state.update { State(it.generation + 1, emptyMap()) }
    }

    /**
     * @return false if [clear] ran after [entry] was added, a taken share is then of a login that has ended.
     */
    fun isCurrentGeneration(entry: Entry): Boolean = entry.generation == _state.value.generation

    companion object {
        /**
         * The longest text that is taken from a share, and the longest draft that a share may grow.
         */
        const val MAX_TEXT_LENGTH = 5000

        private const val SEPARATOR = "\n\n"

        private const val MAX_DESTINATIONS = 3

        private const val MAX_SHARES_PER_DESTINATION = 5

        /**
         * The most files that are taken from one share.
         */
        const val MAX_FILES_PER_SHARE = 10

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
