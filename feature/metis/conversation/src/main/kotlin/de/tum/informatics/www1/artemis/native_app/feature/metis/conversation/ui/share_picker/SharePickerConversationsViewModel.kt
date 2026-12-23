package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.share_picker

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.retryOnInternet
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.model.account.BaseAccount
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.ui.shared.allowsTopLevelMessages
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The conversations of one course for the share picker, loaded with the login that is signed in. Another login or
 * server loads them again and never shows those of the one before, a logout shows none.
 */
class SharePickerConversationsViewModel(
    private val courseId: Long,
    private val accountService: AccountService,
    private val serverConfigurationService: ServerConfigurationService,
    private val conversationService: ConversationService,
    private val networkStatusProvider: NetworkStatusProvider,
    coroutineContext: CoroutineContext = EmptyCoroutineContext
) : ViewModel() {

    private val reload = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    val conversations: StateFlow<DataState<List<Conversation>>> =
        combine(
            accountService.authenticationData,
            serverConfigurationService.serverUrl,
            reload.onStart { emit(Unit) }
        ) { authentication, serverUrl, _ -> authentication to serverUrl }
            .flatMapLatest { (authentication, serverUrl) ->
                if (authentication !is AccountService.AuthenticationData.LoggedIn) {
                    flowOf(DataState.Loading())
                } else {
                    retryOnInternet(networkStatusProvider.currentNetworkStatus) {
                        conversationService.getConversations(courseId, authentication.authToken, serverUrl)
                    }
                }
            }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, DataState.Loading())

    fun onUpdateQuery(query: String) {
        _query.value = query
    }

    fun onRequestReload() {
        reload.tryEmit(Unit)
    }
}

/**
 * A conversation of the picker.
 * @param name the name that is shown, sorted and searched by, never blank.
 * @param disabledReason why no share can be posted in the conversation, null if it can.
 */
data class SharePickerConversationItem(
    val conversation: Conversation,
    val name: String,
    val disabledReason: DisabledReason?
) {
    val isEnabled: Boolean get() = disabledReason == null

    enum class DisabledReason {
        ANNOUNCEMENTS_ONLY,
        ARCHIVED
    }
}

data class SharePickerSections(
    val channels: List<SharePickerConversationItem>,
    val groupChats: List<SharePickerConversationItem>,
    val directMessages: List<SharePickerConversationItem>
) {
    val isEmpty: Boolean get() = channels.isEmpty() && groupChats.isEmpty() && directMessages.isEmpty()
}

/**
 * The conversations whose name contains [query], by kind and in the order of their names.
 * @param fallbackName the name of a conversation that has none, e.g. a one-to-one chat without its partner.
 */
fun sharePickerSections(conversations: List<Conversation>, query: String, fallbackName: String): SharePickerSections {
    val trimmedQuery = query.trim()
    val items = conversations
        .map { conversation ->
            SharePickerConversationItem(
                conversation = conversation,
                name = conversation.safeName() ?: fallbackName,
                disabledReason = conversation.disabledReason()
            )
        }
        .filter { it.name.contains(trimmedQuery, ignoreCase = true) }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { item: SharePickerConversationItem -> item.name }.thenBy { it.conversation.id })
    return SharePickerSections(
        channels = items.filter { it.conversation is ChannelChat },
        groupChats = items.filter { it.conversation is GroupChat },
        directMessages = items.filter { it.conversation is OneToOneChat }
    )
}

private fun Conversation.disabledReason(): SharePickerConversationItem.DisabledReason? = when {
    allowsTopLevelMessages() -> null
    this is ChannelChat && isArchived -> SharePickerConversationItem.DisabledReason.ARCHIVED
    else -> SharePickerConversationItem.DisabledReason.ANNOUNCEMENTS_ONLY
}

/**
 * Unlike the name of the conversation list, never fails for a one-to-one chat without its partner.
 * @return null if the conversation has no name that is not blank.
 */
private fun Conversation.safeName(): String? = when (this) {
    is ChannelChat -> name
    is GroupChat -> name?.takeIf { it.isNotBlank() }
        ?: members.filterNot { it.isRequestingUser }.mapNotNull { it.safeName() }.joinToString()
    is OneToOneChat -> members.firstOrNull { !it.isRequestingUser }?.safeName()
}?.trim()?.takeIf { it.isNotEmpty() }

private fun BaseAccount.safeName(): String? =
    name?.trim()?.takeIf { it.isNotEmpty() } ?: "$firstName $lastName".trim().takeIf { it.isNotEmpty() }
