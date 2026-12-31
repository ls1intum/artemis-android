package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings

import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.common.flatMapLatest
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.filterSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.performAutoReloadingNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.ui.ReloadableViewModel
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationNotFoundException
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.getConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.subscribeToConversationUpdates
import io.ktor.client.plugins.ClientRequestException
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.plus
import kotlin.coroutines.CoroutineContext

abstract class SettingsBaseViewModel(
    initialCourseId: Long,
    initialConversationId: Long,
    protected val conversationService: ConversationService,
    protected val accountService: AccountService,
    protected val serverConfigurationService: ServerConfigurationService,
    protected val networkStatusProvider: NetworkStatusProvider,
    accountDataService: AccountDataService,
    websocketProvider: WebsocketProvider,
    private val coroutineContext: CoroutineContext
) : ReloadableViewModel() {

    protected val conversationSettings = MutableStateFlow(ConversationSettings(initialCourseId, initialConversationId))

    private val clientId: Flow<Long> = accountDataService.performAutoReloadingNetworkCall(
        networkStatusProvider = networkStatusProvider,
        manualReloadFlow = requestReload
    ) {
        getAccountData().bind { it.id }
    }
        .filterSuccess()

    /**
     * Emits when the server reports a change of the opened conversation, e.g. another user added or removed a member
     * or changed a moderator.
     */
    private val conversationUpdates: Flow<Unit> = flatMapLatest(
        conversationSettings,
        clientId
    ) { convSettings, clientId ->
        websocketProvider.subscribeToConversationUpdates(clientId, convSettings.courseId)
            .filter { it.action == MetisCrudAction.UPDATE && it.conversation.id == convSettings.conversationId }
            .map { }
    }
        .shareIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, replay = 0)

    private val refreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Emits when the paged members have to be loaded again. Use [loadConversationData] for everything else.
     */
    protected val reloadConversationData: Flow<Unit> = merge(requestReload, conversationUpdates)

    protected val loadedConversation: StateFlow<DataState<Conversation>> =
        loadConversationData(onRefreshed = { onConversationRefreshed() }) { convSettings, authToken, serverUrl ->
            conversationService
                .getConversation(convSettings.courseId, convSettings.conversationId, authToken, serverUrl)
        }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    val clientUsername: StateFlow<DataState<String>> = accountDataService.performAutoReloadingNetworkCall(
        networkStatusProvider = networkStatusProvider,
        manualReloadFlow = requestReload
    ) {
        getAccountData().bind { it.username.orEmpty() }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    /**
     * Loads data of the opened conversation, and loads it again on request and when the server reports a change.
     *
     * After a reported change or [refreshConversationData], the previous data stays until the new data is loaded. A
     * loading state would replace the whole screen, and with it a dialog that is waiting for the result of an action:
     * the server reports the change made by the user's own action as well, often before it answers the request.
     *
     * After [refreshConversationData], a failure is still shown if the user has no access to the conversation any more.
     *
     * @param onRefreshed called after the data requested by [refreshConversationData] has been emitted.
     */
    protected fun <T> loadConversationData(
        onRefreshed: () -> Unit = {},
        load: suspend (ConversationSettings, authToken: String, serverUrl: String) -> NetworkResponse<T>
    ): Flow<DataState<T>> = flatMapLatest(
        conversationSettings,
        accountService.authToken,
        serverConfigurationService.serverUrl,
        requestReload.onStart { emit(Unit) }
    ) { convSettings, authToken, serverUrl, _ ->
        flow {
            var isLoaded = false
            // Stays set until the refresh is answered, also when a reported change replaces its request
            var isRefreshPending = false
            merge(conversationUpdates.map { false }, refreshRequests.map { true })
                .onStart { emit(false) }
                .flatMapLatest { isRefreshRequest ->
                    val isRefresh = isRefreshRequest || isRefreshPending
                    isRefreshPending = isRefresh
                    retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                        load(convSettings, authToken, serverUrl)
                    }
                        .map { dataState -> isRefresh to dataState }
                }
                .collect { (isRefresh, dataState) ->
                    if (dataState is DataState.Success) {
                        isLoaded = true
                    } else if (isRefresh && dataState is DataState.Failure && isConversationGone(dataState.throwable)) {
                        isLoaded = false
                    }
                    if (dataState is DataState.Success || !isLoaded) emit(dataState)

                    if (isRefresh && dataState is DataState.Success) {
                        isRefreshPending = false
                        onRefreshed()
                    }
                }
        }
    }

    /**
     * Loads the conversation again, e.g. because its screen is shown again, and keeps the shown data until then.
     */
    open fun refreshConversationData() {
        refreshRequests.tryEmit(Unit)
    }

    /**
     * Called when [loadedConversation] holds the conversation requested by [refreshConversationData].
     */
    protected open fun onConversationRefreshed() = Unit

    private fun isConversationGone(throwable: Throwable): Boolean = when (throwable) {
        is ConversationNotFoundException -> true
        is ClientRequestException -> throwable.response.status in listOf(HttpStatusCode.Forbidden, HttpStatusCode.NotFound)
        else -> false
    }

    fun kickMember(username: String): Deferred<Boolean> {
        return performActionOnUser(username, ConversationService::kickMember)
    }

    fun grantModerationRights(conversationUser: ConversationUser): Deferred<Boolean> {
        return performActionOnUser(conversationUser.username.orEmpty(), ConversationService::grantModerationRights)
    }

    fun revokeModerationRights(conversationUser: ConversationUser): Deferred<Boolean> {
        return performActionOnUser(conversationUser.username.orEmpty(), ConversationService::revokeModerationRights)
    }

    private fun performActionOnUser(
        username: String,
        action: suspend ConversationService.(Long, Conversation, String, String, String) -> NetworkResponse<Boolean>
    ): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val conversation = loadedConversation.value.orNull() ?: return@async false

            conversationService.action(
                conversationSettings.value.courseId,
                conversation,
                username,
                accountService.authToken.first(),
                serverConfigurationService.serverUrl.first()
            )
                .or(false)
                .also { successful ->
                    if (successful) {
                        onRequestReload()
                    }
                }
        }
    }

    open fun updateConversation(courseId: Long, conversationId: Long) {
        conversationSettings.value = ConversationSettings(courseId, conversationId)
    }

    protected data class ConversationSettings(val courseId: Long, val conversationId: Long)
}
