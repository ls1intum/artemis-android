package de.tum.informatics.www1.artemis.native_app.feature.push.session

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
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

    /**
     * Written before a firebase token mutation starts, removed once it has completed. A record that is still present
     * belongs to an interrupted mutation, which is finished before any registration is accepted.
     */
    suspend fun writeTokenMutation(mutation: TokenMutation)

    suspend fun clearTokenMutation()

    suspend fun tokenMutation(): TokenMutation?
}

/**
 * A firebase token mutation of the [PushRegistrationCoordinator].
 * @property oldTokenHash the hash of the token the mutation replaces or deletes, null if none was known.
 * @property serverUrl the server the user opted out from, only set for [Type.OPT_OUT].
 * @property loginName the user who opted out, only set for [Type.OPT_OUT].
 */
data class TokenMutation(
    val type: Type,
    val oldTokenHash: String?,
    val serverUrl: String?,
    val loginName: String?,
    val operationId: String
) {
    enum class Type {
        /**
         * The token is replaced because the server may still remove its registration later.
         */
        ROTATE,

        /**
         * The user disabled push notifications for [serverUrl]: token and installation are deleted and the
         * registration is removed from the server.
         */
        OPT_OUT
    }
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
        private val MUTATION_TYPE = stringPreferencesKey("token_mutation_type")
        private val MUTATION_OLD_TOKEN_HASH = stringPreferencesKey("token_mutation_old_token_hash")
        private val MUTATION_SERVER_URL = stringPreferencesKey("token_mutation_server_url")
        private val MUTATION_LOGIN_NAME = stringPreferencesKey("token_mutation_login_name")
        private val MUTATION_OPERATION_ID = stringPreferencesKey("token_mutation_operation_id")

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

    override suspend fun writeTokenMutation(mutation: TokenMutation) {
        // One edit, so that a record is either complete or absent.
        context.pushTokenJournalStore.edit { data ->
            data[MUTATION_TYPE] = mutation.type.name
            data[MUTATION_OPERATION_ID] = mutation.operationId
            if (mutation.oldTokenHash != null) {
                data[MUTATION_OLD_TOKEN_HASH] = mutation.oldTokenHash
            } else {
                data.remove(MUTATION_OLD_TOKEN_HASH)
            }
            if (mutation.serverUrl != null) {
                data[MUTATION_SERVER_URL] = mutation.serverUrl
            } else {
                data.remove(MUTATION_SERVER_URL)
            }
            if (mutation.loginName != null) {
                data[MUTATION_LOGIN_NAME] = mutation.loginName
            } else {
                data.remove(MUTATION_LOGIN_NAME)
            }
        }
    }

    override suspend fun clearTokenMutation() {
        context.pushTokenJournalStore.edit { data ->
            data.remove(MUTATION_TYPE)
            data.remove(MUTATION_OPERATION_ID)
            data.remove(MUTATION_OLD_TOKEN_HASH)
            data.remove(MUTATION_SERVER_URL)
            data.remove(MUTATION_LOGIN_NAME)
        }
    }

    override suspend fun tokenMutation(): TokenMutation? {
        val data = context.pushTokenJournalStore.data.first()
        val type = data[MUTATION_TYPE] ?: return null
        return TokenMutation(
            type = TokenMutation.Type.valueOf(type),
            oldTokenHash = data[MUTATION_OLD_TOKEN_HASH],
            serverUrl = data[MUTATION_SERVER_URL],
            loginName = data[MUTATION_LOGIN_NAME],
            operationId = data[MUTATION_OPERATION_ID].orEmpty()
        )
    }

    private fun Preferences.outstandingEntries(): Set<String> = this[OUTSTANDING_UNSUBSCRIBES].orEmpty()

    private fun entry(tokenHash: String, operationId: String) = "$tokenHash$SEPARATOR$operationId"
}
