package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network

import de.tum.informatics.www1.artemis.native_app.core.data.ContentNotFoundException
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.UserIdentifier
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.CourseUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ChannelChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.GroupChat
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat

interface ConversationService {

    suspend fun getConversations(
        courseId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<List<Conversation>>

    suspend fun searchForPotentialCommunicationParticipants(
        courseId: Long,
        query: String,
        includeStudents: Boolean,
        includeTutors: Boolean,
        includeInstructors: Boolean,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<List<CourseUser>>

    suspend fun createOneToOneConversation(
        courseId: Long,
        partnerUserIdentifier: UserIdentifier,
        authToken: String,
        serverUrl: String
    ) = when (partnerUserIdentifier) {
        is UserIdentifier.Username -> {
            createOneToOneConversation(courseId, partnerUserIdentifier.username, authToken, serverUrl)
        }
        is UserIdentifier.UserId -> {
            createOneToOneConversation(courseId, partnerUserIdentifier.userId, authToken, serverUrl)
        }
    }

    suspend fun createOneToOneConversation(
        courseId: Long,
        partner: String,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<OneToOneChat>

    suspend fun createOneToOneConversation(
        courseId: Long,
        partnerId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<OneToOneChat>

    suspend fun createGroupChat(
        courseId: Long,
        groupMembers: List<String>,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<GroupChat>

    suspend fun createChannel(
        courseId: Long,
        name: String,
        description: String,
        isPublic: Boolean,
        isAnnouncement: Boolean,
        isCourseWide: Boolean,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<ChannelChat>

    suspend fun updateConversation(
        courseId: Long,
        conversationId: Long,
        newName: String?,
        newDescription: String?,
        newTopic: String?,
        conversation: Conversation,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun getMembers(
        courseId: Long,
        conversationId: Long,
        query: String,
        size: Int,
        pageNum: Int,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<List<ConversationUser>>

    suspend fun kickMember(
        courseId: Long,
        conversation: Conversation,
        user: String,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun registerMembers(
        courseId: Long,
        conversation: Conversation,
        users: List<String>,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun grantModerationRights(
        courseId: Long,
        conversation: Conversation,
        user: String,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun revokeModerationRights(
        courseId: Long,
        conversation: Conversation,
        user: String,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun archiveChannel(
        courseId: Long,
        conversationId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun unarchiveChannel(
        courseId: Long,
        conversationId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun markConversationAsHidden(
        courseId: Long,
        conversationId: Long,
        hidden: Boolean,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun markConversationAsFavorite(
        courseId: Long,
        conversationId: Long,
        favorite: Boolean,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun markConversationMuted(
        courseId: Long,
        conversationId: Long,
        muted: Boolean,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun markConversationAsRead(
        courseId: Long,
        conversationId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    /**
     * Loads the newest [count] top-level messages of the conversation, newest first.
     */
    suspend fun getNewestMessages(
        courseId: Long,
        conversationId: Long,
        count: Int,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<List<StandalonePost>>

    /**
     * Marks the given message and every later message of the conversation as unread for the user.
     * The server rejects the user's own messages.
     */
    suspend fun markMessageAsUnread(
        courseId: Long,
        conversationId: Long,
        messageId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun markAllConversationsAsRead(
        courseId: Long,
        serverUrl: String,
        authToken: String
    ): NetworkResponse<Boolean>

    suspend fun deleteChannel(
        courseId: Long,
        conversationId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>

    suspend fun toggleChannelPrivacy(
        courseId: Long,
        conversationId: Long,
        authToken: String,
        serverUrl: String
    ): NetworkResponse<Boolean>
}

/** The server answered, but the conversation is not among those of the user. */
class ConversationNotFoundException : ContentNotFoundException("Conversation not found")

suspend fun ConversationService.getConversation(
    courseId: Long,
    conversationId: Long,
    authToken: String,
    serverUrl: String
): NetworkResponse<Conversation> {
    return getConversations(courseId, authToken, serverUrl)
        .bind { conversations ->
            conversations.firstOrNull { it.id == conversationId }
        }
        .then { conversation ->
            if (conversation != null) {
                NetworkResponse.Response(conversation)
            } else {
                NetworkResponse.Failure(ConversationNotFoundException())
            }
        }
}
