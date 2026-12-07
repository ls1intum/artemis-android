package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.RetireReason
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournal
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournalStore
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionPhase
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import kotlinx.coroutines.flow.first

private val Context.sessionJournalStore by preferencesDataStore("session_journal")

/**
 * Keeps the [SessionJournal] in its own DataStore, every write replaces the whole journal in one edit.
 */
internal class DataStoreSessionJournalStore(private val context: Context) : SessionJournalStore {

    private companion object {
        private val GENERATION = longPreferencesKey("generation")
        private val CREDENTIAL_REVISION = longPreferencesKey("credential_revision")
        private val BOOTSTRAPPED = booleanPreferencesKey("bootstrapped")

        private val PHASE = stringPreferencesKey("phase")
        private val SERVER_URL = stringPreferencesKey("server_url")
        private val LOGIN_NAME = stringPreferencesKey("login_name")
        private val TOKEN_GENERATION = longPreferencesKey("token_generation")
        private val REVISION = longPreferencesKey("revision")
        private val PERSISTENT = booleanPreferencesKey("persistent")
        private val PROVISIONAL = booleanPreferencesKey("provisional")
        private val REFRESH = booleanPreferencesKey("refresh")
        private val REASON = stringPreferencesKey("reason")
        private val CREDENTIALS_REMOVED = booleanPreferencesKey("credentials_removed")
        private val CLEANUP_DONE = stringSetPreferencesKey("cleanup_done")

        private const val PHASE_STARTING = "STARTING"
        private const val PHASE_READY = "READY"
        private const val PHASE_RETIRING = "RETIRING"
    }

    override suspend fun read(): SessionJournal {
        val data = context.sessionJournalStore.data.first()
        return SessionJournal(
            generation = data[GENERATION] ?: 0L,
            credentialRevision = data[CREDENTIAL_REVISION] ?: 0L,
            phase = data.readPhase(),
            bootstrapped = data[BOOTSTRAPPED] ?: false
        )
    }

    override suspend fun write(journal: SessionJournal) {
        context.sessionJournalStore.edit { data ->
            data.clear()
            data[GENERATION] = journal.generation
            data[CREDENTIAL_REVISION] = journal.credentialRevision
            data[BOOTSTRAPPED] = journal.bootstrapped
            data.writePhase(journal.phase)
        }
    }

    private fun Preferences.readPhase(): SessionPhase {
        val phase = this[PHASE] ?: return SessionPhase.LoggedOut
        val token = SessionToken(
            serverUrl = this[SERVER_URL] ?: return SessionPhase.LoggedOut,
            loginName = this[LOGIN_NAME] ?: return SessionPhase.LoggedOut,
            generation = this[TOKEN_GENERATION] ?: return SessionPhase.LoggedOut
        )
        return when (phase) {
            PHASE_STARTING -> SessionPhase.Starting(
                token = token,
                revision = this[REVISION] ?: 0L,
                persistent = this[PERSISTENT] ?: false,
                provisional = this[PROVISIONAL] ?: false,
                refresh = this[REFRESH] ?: false
            )

            PHASE_READY -> SessionPhase.Ready(
                token = token,
                revision = this[REVISION] ?: 0L,
                persistent = this[PERSISTENT] ?: false
            )

            PHASE_RETIRING -> SessionPhase.Retiring(
                token = token,
                reason = this[REASON]?.let { reason -> RetireReason.entries.firstOrNull { it.name == reason } }
                    ?: RetireReason.CREDENTIALS_LOST,
                credentialsRemoved = this[CREDENTIALS_REMOVED] ?: false,
                cleanupDone = this[CLEANUP_DONE].orEmpty()
            )

            else -> SessionPhase.LoggedOut
        }
    }

    private fun MutablePreferences.writePhase(phase: SessionPhase) {
        when (phase) {
            SessionPhase.LoggedOut -> Unit
            is SessionPhase.Starting -> {
                this[PHASE] = PHASE_STARTING
                writeToken(phase.token)
                this[REVISION] = phase.revision
                this[PERSISTENT] = phase.persistent
                this[PROVISIONAL] = phase.provisional
                this[REFRESH] = phase.refresh
            }

            is SessionPhase.Ready -> {
                this[PHASE] = PHASE_READY
                writeToken(phase.token)
                this[REVISION] = phase.revision
                this[PERSISTENT] = phase.persistent
            }

            is SessionPhase.Retiring -> {
                this[PHASE] = PHASE_RETIRING
                writeToken(phase.token)
                this[REASON] = phase.reason.name
                this[CREDENTIALS_REMOVED] = phase.credentialsRemoved
                this[CLEANUP_DONE] = phase.cleanupDone
            }
        }
    }

    private fun MutablePreferences.writeToken(token: SessionToken) {
        this[SERVER_URL] = token.serverUrl
        this[LOGIN_NAME] = token.loginName
        this[TOKEN_GENERATION] = token.generation
    }
}
