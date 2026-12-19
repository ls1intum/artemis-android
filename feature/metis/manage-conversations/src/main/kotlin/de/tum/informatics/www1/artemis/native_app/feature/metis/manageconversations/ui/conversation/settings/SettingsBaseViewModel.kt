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
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.getConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.subscribeToConversationUpdates
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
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
        .shareIn(viewModelScope + coroutineContext, SharingStarted.WhileSubscribed(), replay = 0)

    /**
     * Emits when the conversation and its members have to be loaded again.
     */
    protected val reloadConversationData: Flow<Unit> = merge(requestReload, conversationUpdates)

    protected val loadedConversation: StateFlow<DataState<Conversation>> = flatMapLatest(
        conversationSettings,
        accountService.authToken,
        serverConfigurationService.serverUrl,
        reloadConversationData.onStart { emit(Unit) }
    ) { convSettings, authToken, serverUrl, _ ->
        retryOnInternet(networkStatusProvider.currentNetworkStatus) {
            conversationService
                .getConversation(convSettings.courseId, convSettings.conversationId, authToken, serverUrl)
        }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    val clientUsername: StateFlow<DataState<String>> = accountDataService.performAutoReloadingNetworkCall(
        networkStatusProvider = networkStatusProvider,
        manualReloadFlow = requestReload
    ) {
        getAccountData().bind { it.username.orEmpty() }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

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
