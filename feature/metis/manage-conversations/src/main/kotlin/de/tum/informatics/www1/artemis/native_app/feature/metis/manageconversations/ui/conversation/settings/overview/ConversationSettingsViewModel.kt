package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.overview

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.tum.informatics.www1.artemis.native_app.core.data.DataState
import de.tum.informatics.www1.artemis.native_app.core.data.onFailure
import de.tum.informatics.www1.artemis.native_app.core.data.onSuccess
import de.tum.informatics.www1.artemis.native_app.core.data.orNull
import de.tum.informatics.www1.artemis.native_app.core.data.service.network.AccountDataService
import de.tum.informatics.www1.artemis.native_app.core.data.stateIn
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import de.tum.informatics.www1.artemis.native_app.core.datastore.authToken
import de.tum.informatics.www1.artemis.native_app.core.device.NetworkStatusProvider
import de.tum.informatics.www1.artemis.native_app.core.websocket.WebsocketProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.common.mapIsChannelNameIllegal
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.common.mapIsDescriptionOrTopicIllegal
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.settings.SettingsBaseViewModel
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.plus
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

internal class ConversationSettingsViewModel(
    initialCourseId: Long,
    initialConversationId: Long,
    conversationService: ConversationService,
    accountService: AccountService,
    serverConfigurationService: ServerConfigurationService,
    networkStatusProvider: NetworkStatusProvider,
    accountDataService: AccountDataService,
    websocketProvider: WebsocketProvider,
    private val savedStateHandle: SavedStateHandle,
    private val coroutineContext: CoroutineContext = EmptyCoroutineContext
) : SettingsBaseViewModel(
    initialCourseId,
    initialConversationId,
    conversationService,
    accountService,
    serverConfigurationService,
    networkStatusProvider,
    accountDataService,
    websocketProvider,
    coroutineContext
) {

    companion object {
        private const val KEY_NAME = "name"
        private const val KEY_DESCRIPTION = "description"
        private const val KEY_TOPIC = "topic"

        /** The conversation that the unsaved values belong to. */
        private const val KEY_EDITED_COURSE_ID = "edited_course_id"
        private const val KEY_EDITED_CONVERSATION_ID = "edited_conversation_id"

        private const val TAG = "ConversationSettingsViewModel"
    }

    init {
        // The restored values are those of the conversation that was shown last, not necessarily of this one
        discardUnsavedValuesOfOtherConversation(ConversationSettings(initialCourseId, initialConversationId))
    }

    private val _name: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_NAME, null)
    private val _description: StateFlow<String?> =
        savedStateHandle.getStateFlow(KEY_DESCRIPTION, null)
    private val _topic: StateFlow<String?> = savedStateHandle.getStateFlow(KEY_TOPIC, null)

    val isNameIllegal: StateFlow<Boolean> = _name
        .map { it.orEmpty() }
        .mapIsChannelNameIllegal()
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    val isDescriptionIllegal: StateFlow<Boolean> = _description
        .map { it.orEmpty() }
        .mapIsDescriptionOrTopicIllegal()
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    val isTopicIllegal: StateFlow<Boolean> = _topic
        .map { it.orEmpty() }
        .mapIsDescriptionOrTopicIllegal()
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    private val _onChannelDeleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val onChannelDeleted = _onChannelDeleted.asSharedFlow()

    private val savedName = MutableStateFlow<String?>(null)
    private val savedDescription = MutableStateFlow<String?>(null)
    private val savedTopic = MutableStateFlow<String?>(null)

    /** Discards the saved values that a requested refresh replaces, but not those saved in the meantime. */
    private var discardRefreshedValues: () -> Unit = {}

    val conversation: StateFlow<DataState<Conversation>> = combine(
        loadedConversation,
        savedName,
        savedDescription,
        savedTopic
    ) { convDataState, savedName, savedDescription, savedTopic ->
        convDataState.bind { conversation ->
            copyConversationWithSavedValues(conversation, savedName, savedDescription, savedTopic)
        }
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    val previewMembers: StateFlow<DataState<List<ConversationUser>>> =
        loadConversationData { conversationSettings, authToken, serverUrl ->
            conversationService.getMembers(
                courseId = conversationSettings.courseId,
                conversationId = conversationSettings.conversationId,
                query = "",
                size = 10,
                pageNum = 0,
                authToken = authToken,
                serverUrl = serverUrl
            )
        }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly)

    private val isNameDirty = isDirtyFlow(_name) {
        when (this) {
            is ChannelChat -> name
            is GroupChat -> name
            is OneToOneChat -> null
        }
    }
    private val isDescriptionDirty = isDirtyFlow(_description) {
        when (this) {
            is ChannelChat -> description
            is GroupChat -> null
            is OneToOneChat -> null
        }
    }

    private val isTopicDirty = isDirtyFlow(_topic) {
        when (this) {
            is ChannelChat -> topic
            is GroupChat -> null
            is OneToOneChat -> null
        }
    }

    /**
     * If the user has made changes we can sync with the server.
     */
    val isDirty: StateFlow<Boolean> =
        combine(
            isNameDirty,
            isDescriptionDirty,
            isTopicDirty
        ) { name, description, topic ->
            name || description || topic
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    /**
     * If no custom name is set displays the name of the conversation.
     * In the case of a group chat that has no name, an empty string is returned.
     */
    val name: StateFlow<String> = combine(conversation, _name) { conversation, customName ->
        customName ?: conversation.bind {
            when (it) {
                is ChannelChat -> it.name
                is GroupChat -> it.name.orEmpty()
                is OneToOneChat -> ""
            }
        }.orElse("")
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, "")

    val description: StateFlow<String> =
        combine(conversation, _description) { conversation, customDescription ->
            customDescription ?: conversation.bind {
                when (it) {
                    is ChannelChat -> it.description.orEmpty()
                    is GroupChat -> ""
                    is OneToOneChat -> ""
                }
            }.orElse("")
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, "")

    val topic: StateFlow<String> = combine(conversation, _topic) { conversation, customTopic ->
        customTopic ?: conversation.bind {
            when (it) {
                is ChannelChat -> it.topic.orEmpty()
                is GroupChat -> ""
                is OneToOneChat -> ""
            }
        }.orElse("")
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, "")

    val canEdit: StateFlow<Boolean> = conversation.map { conversationDataState ->
        conversationDataState.bind { conversation ->
            when (conversation) {
                is ChannelChat -> conversation.hasChannelModerationRights
                is GroupChat -> conversation.isMember
                is OneToOneChat -> false
            }
        }.orElse(false)
    }
        .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    val canSave: StateFlow<Boolean> =
        combine(isNameIllegal, isDescriptionIllegal, isTopicIllegal) { a, b, c ->
            !a && !b && !c
        }
            .stateIn(viewModelScope + coroutineContext, SharingStarted.Eagerly, false)

    fun saveChanges(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val conversation = conversation.value.orNull() ?: return@async false

            val newName = _name.value
            val newDescription = _description.value
            val newTopic = _topic.value

            conversationService
                .updateConversation(
                    courseId = conversationSettings.value.courseId,
                    conversationId = conversationSettings.value.conversationId,
                    newName = newName,
                    newDescription = newDescription,
                    newTopic = newTopic,
                    conversation = conversation,
                    authToken = accountService.authToken.first(),
                    serverUrl = serverConfigurationService.serverUrl.first()
                )
                .onSuccess { success ->
                    if (success) {
                        // A field without a change keeps the value that was saved before
                        if (newName != null) savedName.value = newName
                        if (newDescription != null) savedDescription.value = newDescription
                        if (newTopic != null) savedTopic.value = newTopic
                    }
                }
                .or(false)
        }
    }

    fun leaveConversation(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            // Leaving the conversation is like kicking yourself
            kickMember(clientUsername.value.orNull() ?: return@async false).await()
        }
    }

    fun toggleChannelArchivation(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val conversation = conversation.value.orNull() as? ChannelChat
                ?: return@async false

            val result = if (conversation.isArchived) {
                conversationService.unarchiveChannel(
                    courseId = conversationSettings.value.courseId,
                    conversationId = conversationSettings.value.conversationId,
                    authToken = accountService.authToken.first(),
                    serverUrl = serverConfigurationService.serverUrl.first()
                )
            } else {
                conversationService.archiveChannel(
                    courseId = conversationSettings.value.courseId,
                    conversationId = conversationSettings.value.conversationId,
                    authToken = accountService.authToken.first(),
                    serverUrl = serverConfigurationService.serverUrl.first()
                )
            }
                .onFailure {
                    Log.d(TAG, "Could not perform channel archivation", it)
                }
                .or(false)

            if (result) {
                requestReload.tryEmit(Unit)
            }

            result
        }
    }

    fun updateName(name: String) {
        savedStateHandle[KEY_NAME] = name
    }

    fun updateDescription(description: String) {
        savedStateHandle[KEY_DESCRIPTION] = description
    }

    fun updateTopic(topic: String) {
        savedStateHandle[KEY_TOPIC] = topic
    }

    override fun onRequestReload() {
        super.onRequestReload()

        savedName.value = null
        savedDescription.value = null
        savedTopic.value = null
    }

    /**
     * Keeps what the user has not saved yet. What is saved is shown until the refreshed conversation replaces it.
     */
    override fun refreshConversationData() {
        val shown = conversation.value.orNull()
        discardIfSaved(KEY_NAME, (shown as? ChannelChat)?.name ?: (shown as? GroupChat)?.name)
        discardIfSaved(KEY_DESCRIPTION, (shown as? ChannelChat)?.description)
        discardIfSaved(KEY_TOPIC, (shown as? ChannelChat)?.topic)

        val name = savedName.value
        val description = savedDescription.value
        val topic = savedTopic.value
        discardRefreshedValues = {
            savedName.compareAndSet(name, null)
            savedDescription.compareAndSet(description, null)
            savedTopic.compareAndSet(topic, null)
        }

        super.refreshConversationData()
    }

    override fun onConversationRefreshed() = discardRefreshedValues()

    private fun discardIfSaved(key: String, shownValue: String?) {
        if (savedStateHandle.get<String>(key) == shownValue) savedStateHandle[key] = null
    }

    override fun updateConversation(courseId: Long, conversationId: Long) {
        // Also called when the screen is shown again, see refreshConversationData for the values of the user
        if (conversationSettings.value == ConversationSettings(courseId, conversationId)) return

        super.updateConversation(courseId, conversationId)

        discardUnsavedValuesOfOtherConversation(ConversationSettings(courseId, conversationId))

        savedName.value = null
        savedDescription.value = null
        savedTopic.value = null
    }

    private fun discardUnsavedValuesOfOtherConversation(shown: ConversationSettings) {
        if (savedStateHandle.get<Long>(KEY_EDITED_COURSE_ID) == shown.courseId &&
            savedStateHandle.get<Long>(KEY_EDITED_CONVERSATION_ID) == shown.conversationId
        ) return

        savedStateHandle[KEY_NAME] = null
        savedStateHandle[KEY_DESCRIPTION] = null
        savedStateHandle[KEY_TOPIC] = null
        savedStateHandle[KEY_EDITED_COURSE_ID] = shown.courseId
        savedStateHandle[KEY_EDITED_CONVERSATION_ID] = shown.conversationId
    }

    private fun <T> isDirtyFlow(
        localValueFlow: Flow<T>,
        getCurrentValue: Conversation.() -> T
    ): Flow<Boolean> = combine(localValueFlow, conversation) { localValue, conversationDataState ->
        conversationDataState.bind(getCurrentValue).bind { localValue != null && it != localValue }
            .orElse(false)
    }

    private fun copyConversationWithSavedValues(
        conversation: Conversation,
        savedName: String?,
        savedDescription: String?,
        savedTopic: String?
    ) = when (conversation) {
        is ChannelChat -> {
            conversation
                .let {
                    if (savedName != null) {
                        it.copy(name = savedName)
                    } else it
                }
                .let {
                    if (savedDescription != null) {
                        it.copy(description = savedDescription)
                    } else it
                }
                .let {
                    if (savedTopic != null) {
                        it.copy(topic = savedTopic)
                    } else it
                }
        }

        is GroupChat -> {
            conversation
                .let {
                    if (savedName != null) {
                        it.copy(name = savedName)
                    } else it
                }
        }

        is OneToOneChat -> conversation
    }

    fun deleteConversation(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val result =
                conversationService.deleteChannel(
                    courseId = conversationSettings.value.courseId,
                    conversationId = conversationSettings.value.conversationId,
                    authToken = accountService.authToken.first(),
                    serverUrl = serverConfigurationService.serverUrl.first()
                ).onFailure {
                    Log.d(TAG, "Could not delete channel", it)
                }.or(false)

            if (result) {
                _onChannelDeleted.tryEmit(Unit)
            }

            result
        }
    }

    fun toggleChannelPrivacy(): Deferred<Boolean> {
        return viewModelScope.async(coroutineContext) {
            val result = conversationService.toggleChannelPrivacy(
                courseId = conversationSettings.value.courseId,
                conversationId = conversationSettings.value.conversationId,
                authToken = accountService.authToken.first(),
                serverUrl = serverConfigurationService.serverUrl.first()
            ).onFailure {
                    Log.d(TAG, "Failed to toggle channel privacy", it)
                }.or(false)

            if (result) {
                requestReload.tryEmit(Unit)
            }

            result
        }
    }


}
