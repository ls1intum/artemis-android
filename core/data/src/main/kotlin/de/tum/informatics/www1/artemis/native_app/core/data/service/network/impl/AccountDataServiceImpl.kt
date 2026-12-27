package de.tum.informatics.www1.artemis.native_app.core.data.service.network.impl

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.cookieAuth
import de.tum.informatics.www1.artemis.native_app.core.data.performNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedServiceImpl
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AiSelectionUpdateResult
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import de.tum.informatics.www1.artemis.native_app.core.model.account.AiSelectionDecision
import io.ktor.client.call.body
import io.ktor.client.plugins.ClientRequestException
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlin.time.Instant

private val Context.accountDataCache by preferencesDataStore("account_data_cache")

/**
 * Deletes the cached account data of all sessions.
 */
internal suspend fun clearAccountDataCache(context: Context) {
    context.accountDataCache.edit { data -> data.clear() }
}

internal class AccountDataServiceImpl(
    private val context: Context,
    ktorProvider: KtorProvider,
    artemisContextProvider: ArtemisContextProvider,
    private val jsonProvider: JsonProvider,
    private val sessionGate: SessionGate,
) : AccountDataService, LoggedInBasedServiceImpl(ktorProvider, artemisContextProvider) {

    /**
     * The outcome of the last change of the decision on the use of AI. Only written in commits of the gate.
     */
    @Volatile
    private var savedAiSelection: SavedAiSelection? = null

    /**
     * Held while a decision is saved, so that decisions reach the server in the order they were made.
     */
    private val aiSelectionMutex = Mutex()

    override suspend fun getAccountData(): NetworkResponse<Account> {
        val session = sessionGate.awaitSnapshot()
            ?: return NetworkResponse.Failure(IllegalStateException("Not logged in"))

        // Before a running change is over, the server would report a decision that is about to be replaced.
        aiSelectionMutex.withLock { }
        return loadAccount(session)
    }

    /**
     * The request uses the credentials of one session snapshot. Its result is cached for the login of that request
     * and only while that session is current, so a late response never ends up in the cache of another session.
     *
     * A decision on the use of AI that was saved while the request was running is newer than the response and is kept.
     */
    private suspend fun loadAccount(session: SessionSnapshot): NetworkResponse<Account> {
        val savedAtStart = savedAiSelection

        return performNetworkCall {
            ktorProvider.ktorClient.get(session.token.serverUrl) {
                url {
                    appendPathSegments(*Api.Core.Public.path, "account")
                }
                contentType(ContentType.Application.Json)
                cookieAuth(session.authToken)
            }.body<Account>()
        }.bind { account ->
            sessionGate.commitIfCurrent(session.token) {
                val savedMeanwhile = savedAiSelection
                    ?.takeIf { it !== savedAtStart && it.session == session.token }
                val current = if (savedMeanwhile == null) account else account.with(savedMeanwhile)
                writeToCache(session.token, current)
                current
            } ?: account
        }
    }

    override suspend fun updateAiSelection(selection: AiSelectionDecision): AiSelectionUpdateResult {
        val session = sessionGate.awaitSnapshot() ?: return AiSelectionUpdateResult.SessionEnded

        // Closing the screen must not leave a decision that the server has saved unknown to the app. The client's
        // timeouts limit how long this takes.
        val result = withContext(NonCancellable) {
            aiSelectionMutex.withLock {
                // The session may have ended while an earlier change was saved.
                if (sessionGate.isCurrent(session.token)) saveAiSelection(session, selection) else null
            }
        }

        return result?.takeIf { sessionGate.isCurrent(session.token) } ?: AiSelectionUpdateResult.SessionEnded
    }

    private suspend fun saveAiSelection(
        session: SessionSnapshot,
        selection: AiSelectionDecision
    ): AiSelectionUpdateResult {
        val response = performNetworkCall {
            ktorProvider.ktorClient.put(session.token.serverUrl) {
                url {
                    appendPathSegments(*Api.Account.path, "users", "select-llm-usage")
                }
                contentType(ContentType.Application.Json)
                cookieAuth(session.authToken)
                setBody(SelectLlmUsageRequest(selection))
            }
        }

        return when {
            response is NetworkResponse.Response -> {
                commitAiSelection(session.token, selection, timestamp = null)
                reloadSavedSelection(session, selection)
            }

            (response as NetworkResponse.Failure).exception is ClientRequestException ->
                AiSelectionUpdateResult.Rejected

            else -> reconcileUnansweredUpdate(session, selection)
        }
    }

    private suspend fun reloadSavedSelection(
        session: SessionSnapshot,
        selection: AiSelectionDecision
    ): AiSelectionUpdateResult {
        val account = loadAccount(session).orNull()
            ?: return AiSelectionUpdateResult.Saved(selection, timestamp = null)
        // Another device may have changed the decision again.
        commitAiSelection(session.token, account.selectedLLMUsage, account.selectedLLMUsageTimestamp)
        return AiSelectionUpdateResult.Saved(account.selectedLLMUsage, account.selectedLLMUsageTimestamp)
    }

    /**
     * The request may have reached the server although its answer did not arrive.
     */
    private suspend fun reconcileUnansweredUpdate(
        session: SessionSnapshot,
        selection: AiSelectionDecision
    ): AiSelectionUpdateResult {
        val account = loadAccount(session).orNull()
        if (account == null) {
            // The cached decision may be outdated now, so it must not be shown as the current one.
            commitAiSelection(session.token, selection = null, timestamp = null)
            return AiSelectionUpdateResult.Unconfirmed(serverState = null)
        }
        val timestamp = account.selectedLLMUsageTimestamp
        if (account.selectedLLMUsage != selection) {
            return AiSelectionUpdateResult.Unconfirmed(
                AiSelectionUpdateResult.Unconfirmed.ServerState(account.selectedLLMUsage, timestamp)
            )
        }
        commitAiSelection(session.token, selection, timestamp)
        return AiSelectionUpdateResult.Saved(selection, timestamp)
    }

    private suspend fun commitAiSelection(
        session: SessionToken,
        selection: AiSelectionDecision?,
        timestamp: Instant?
    ) {
        sessionGate.commitIfCurrent(session) {
            val saved = SavedAiSelection(session, selection, timestamp)
            savedAiSelection = saved
            readFromCache(session.serverUrl, session.loginName)?.let { writeToCache(session, it.with(saved)) }
        }
    }

    /**
     * Copies through JSON, because [Account] is an open class without a copy function.
     */
    private fun Account.with(saved: SavedAiSelection): Account {
        val json = jsonProvider.applicationJsonConfiguration
        val selection = json.encodeToJsonElement(Account(selectedLLMUsage = saved.selection, selectedLLMUsageTimestamp = saved.timestamp))
            .jsonObject
            .filterKeys { it in AI_SELECTION_KEYS }
        val others = json.encodeToJsonElement(this).jsonObject - AI_SELECTION_KEYS
        return json.decodeFromJsonElement(JsonObject(others + selection))
    }

    private suspend fun writeToCache(session: SessionToken, account: Account) {
        context.accountDataCache.edit { data ->
            data[getAccountDataCacheKey(session.serverUrl, session.loginName)] =
                jsonProvider.applicationJsonConfiguration.encodeToString(account)
        }
    }

    override suspend fun getCachedAccountData(): Account? {
        val login = artemisContext()
        return readFromCache(login.serverUrl, login.loginName)
    }

    private suspend fun readFromCache(serverUrl: String, loginName: String): Account? {
        val cacheEntry = context.accountDataCache.data.first()[getAccountDataCacheKey(serverUrl, loginName)]
        if (cacheEntry != null) {
            try {
                val cachedAccount: Account = jsonProvider.applicationJsonConfiguration.decodeFromString(cacheEntry)
                return cachedAccount
            } catch (_: SerializationException) {
            } catch (_: IllegalArgumentException) {
            }
        }

        return null
    }

    private fun getAccountDataCacheKey(serverUrl: String, loginName: String) =
        stringPreferencesKey("$serverUrl $loginName")

    private class SavedAiSelection(
        val session: SessionToken,
        /** Null if the decision is unknown. */
        val selection: AiSelectionDecision?,
        val timestamp: Instant?
    )

    @Serializable
    private data class SelectLlmUsageRequest(val selection: AiSelectionDecision)

    private companion object {
        private val AI_SELECTION_KEYS = setOf("selectedLLMUsage", "selectedLLMUsageTimestamp")
    }
}
