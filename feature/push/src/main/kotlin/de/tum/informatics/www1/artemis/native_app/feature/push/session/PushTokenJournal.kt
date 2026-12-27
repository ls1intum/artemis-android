package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.MessageDigest

/**
 * Remembers which firebase tokens may still be unregistered by the server later, so that a new registration can
 * avoid reusing them. Tokens are only stored as hashes, see [hashFirebaseToken].
 */
interface PushTokenJournal {

    /**
     * Written before the unsubscribe work with [operationId] is enqueued, so that a crash in between leaves the
     * outcome uncertain instead of unknown.
     */
    suspend fun recordOutstandingUnsubscribe(tokenHash: String, operationId: String)

    /**
     * Called once the server confirmed the unsubscribe with [operationId]. Other operations stay outstanding.
     */
    suspend fun acknowledgeUnsubscribe(tokenHash: String, operationId: String)

    /**
     * Marks a token whose registration could not be removed or whose history is unknown.
     */
    suspend fun markTainted(tokenHash: String)

    suspend fun outstandingUnsubscribes(): Map<String, Set<String>>

    suspend fun taintedTokenHashes(): Set<String>
}

fun hashFirebaseToken(firebaseToken: String): String =
    MessageDigest.getInstance("SHA-256")
        .digest(firebaseToken.toByteArray(Charsets.UTF_8))
        .joinToString(separator = "") { byte -> "%02x".format(byte) }

private val Context.pushTokenJournalStore by preferencesDataStore("push_token_journal")

internal class DataStorePushTokenJournal(private val context: Context) : PushTokenJournal {

    private companion object {
        private val OUTSTANDING_UNSUBSCRIBES = stringSetPreferencesKey("outstanding_unsubscribes")
        private val TAINTED_TOKEN_HASHES = stringSetPreferencesKey("tainted_token_hashes")

        private const val SEPARATOR = "|"
    }

    override suspend fun recordOutstandingUnsubscribe(tokenHash: String, operationId: String) {
        context.pushTokenJournalStore.edit { data ->
            data[OUTSTANDING_UNSUBSCRIBES] = data.outstandingEntries() + entry(tokenHash, operationId)
        }
    }

    override suspend fun acknowledgeUnsubscribe(tokenHash: String, operationId: String) {
        context.pushTokenJournalStore.edit { data ->
            data[OUTSTANDING_UNSUBSCRIBES] = data.outstandingEntries() - entry(tokenHash, operationId)
        }
    }

    override suspend fun markTainted(tokenHash: String) {
        context.pushTokenJournalStore.edit { data ->
            data[TAINTED_TOKEN_HASHES] = data[TAINTED_TOKEN_HASHES].orEmpty() + tokenHash
        }
    }

    override suspend fun outstandingUnsubscribes(): Map<String, Set<String>> =
        context.pushTokenJournalStore.data.first()
            .outstandingEntries()
            .map { it.substringBefore(SEPARATOR) to it.substringAfter(SEPARATOR) }
            .groupBy(keySelector = { it.first }, valueTransform = { it.second })
            .mapValues { (_, operationIds) -> operationIds.toSet() }

    override suspend fun taintedTokenHashes(): Set<String> =
        context.pushTokenJournalStore.data.first()[TAINTED_TOKEN_HASHES].orEmpty()

    private fun Preferences.outstandingEntries(): Set<String> = this[OUTSTANDING_UNSUBSCRIBES].orEmpty()

    private fun entry(tokenHash: String, operationId: String) = "$tokenHash$SEPARATOR$operationId"
}
