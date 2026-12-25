package de.tum.informatics.www1.artemis.native_app.core.data.service.network.impl

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.cookieAuth
import de.tum.informatics.www1.artemis.native_app.core.data.onSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.performNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedServiceImpl
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.model.account.Account
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException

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
     * The request uses the credentials of one session snapshot. Its result is cached for the login of that request
     * and only while that session is current, so a late response never ends up in the cache of another session.
     */
    override suspend fun getAccountData(): NetworkResponse<Account> {
        val session = sessionGate.awaitSnapshot()
            ?: return NetworkResponse.Failure(IllegalStateException("Not logged in"))

        return performNetworkCall {
            ktorProvider.ktorClient.get(session.token.serverUrl) {
                url {
                    appendPathSegments(*Api.Core.Public.path, "account")
                }
                contentType(ContentType.Application.Json)
                cookieAuth(session.authToken)
            }.body<Account>()
        }.onSuccess { account ->
            sessionGate.commitIfCurrent(session.token) {
                context.accountDataCache.edit { data ->
                    data[getAccountDataCacheKey(session.token.serverUrl, session.token.loginName)] =
                        jsonProvider.applicationJsonConfiguration.encodeToString(account)
                }
            }
        }
    }

    override suspend fun getCachedAccountData(): Account? {
        val cacheData = context.accountDataCache.data.first()
        val login = artemisContext()
        val cacheKey = getAccountDataCacheKey(login.serverUrl, login.loginName)
        val cacheEntry = cacheData[cacheKey]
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
}
