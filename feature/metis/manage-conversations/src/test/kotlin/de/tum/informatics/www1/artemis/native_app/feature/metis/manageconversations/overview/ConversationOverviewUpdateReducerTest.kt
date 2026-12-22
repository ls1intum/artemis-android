package de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.overview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.model.account.User
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewEffect
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ConversationOverviewUpdateReducer
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.MarkMessagesRead
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ServerSentConversationUpdate
import de.tum.informatics.www1.artemis.native_app.feature.metis.manageconversations.ui.conversation.overview.ServerSentPostUpdate
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisCrudAction
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.MetisPostDTO
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.StandalonePost
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.Conversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.ConversationUser
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class ConversationOverviewUpdateReducerTest {

    private val conversationId = 275L

    private val lastMessageDate = Instant.fromEpochSeconds(1_000)
    private val postDate = Instant.fromEpochSeconds(2_000)

    private val clientId = 1L

    private val cachedConversation = OneToOneChat(
        id = conversationId,
        unreadMessagesCount = 2L,
        lastMessageDate = lastMessageDate,
        isFavorite = true,
        isMuted = false,
        numberOfMembers = 2,
        members = listOf(
            ConversationUser(id = 1L, isRequestingUser = true),
            ConversationUser(id = 2L, isRequestingUser = false)
        )
    )

    // The server sends a reduced conversation for NEW_MESSAGE: no members and no user specific flags.
    private val reducedConversation = OneToOneChat(id = conversationId, unreadMessagesCount = null)

    private val cache: Map<Long, Conversation> = mapOf(conversationId to cachedConversation)

    private val notVisible: (Long) -> Boolean = { false }
    private val visible: (Long) -> Boolean = { true }

    private fun membershipUpdate(action: MetisCrudAction, conversation: Conversation = reducedConversation) =
        ServerSentConversationUpdate(ConversationWebsocketDto(conversation = conversation, action = action))

    private fun postUpdate(
        action: MetisCrudAction,
        conversation: Conversation? = reducedConversation,
        author: User? = null,
        creationDate: Instant = postDate
    ) =
        ServerSentPostUpdate(
            MetisPostDTO(
                post = StandalonePost(id = 1L, author = author, creationDate = creationDate, conversation = conversation),
                action = action
            )
        )

    @Test
    fun `NEW_MESSAGE for a hidden cached conversation increments the unread count and keeps the cached data`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = membershipUpdate(MetisCrudAction.NEW_MESSAGE),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(
            ConversationOverviewEffect.Put(cachedConversation.copy(unreadMessagesCount = 3L)),
            effect
        )
    }

    @Test
    fun `NEW_MESSAGE with a null unread count starts counting at one`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = membershipUpdate(MetisCrudAction.NEW_MESSAGE),
            cachedConversations = mapOf(conversationId to cachedConversation.copy(unreadMessagesCount = null)),
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(
            ConversationOverviewEffect.Put(cachedConversation.copy(unreadMessagesCount = 1L)),
            effect
        )
    }

    @Test
    fun `NEW_MESSAGE for a visible conversation marks it as read`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = membershipUpdate(MetisCrudAction.NEW_MESSAGE),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = visible
        )

        assertEquals(ConversationOverviewEffect.MarkRead(conversationId), effect)
    }

    @Test
    fun `NEW_MESSAGE for an unknown hidden conversation is ignored`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = membershipUpdate(MetisCrudAction.NEW_MESSAGE),
            cachedConversations = emptyMap(),
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(ConversationOverviewEffect.Ignore, effect)
    }

    @Test
    fun `a new message in an unknown visible conversation is marked as read as before`() {
        // Existing behaviour: visibility is checked before the cache lookup.
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = membershipUpdate(MetisCrudAction.NEW_MESSAGE),
            cachedConversations = emptyMap(),
            clientId = clientId,
            isConversationVisible = visible
        )

        assertEquals(ConversationOverviewEffect.MarkRead(conversationId), effect)
    }

    @Test
    fun `membership CREATE and UPDATE store the received conversation`() {
        for (action in listOf(MetisCrudAction.CREATE, MetisCrudAction.UPDATE)) {
            val effect = ConversationOverviewUpdateReducer.effectOf(
                update = membershipUpdate(action, cachedConversation),
                cachedConversations = emptyMap(),
                clientId = clientId,
                isConversationVisible = notVisible
            )

            assertEquals(ConversationOverviewEffect.Put(cachedConversation), effect)
        }
    }

    @Test
    fun `membership DELETE removes the conversation`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = membershipUpdate(MetisCrudAction.DELETE),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(ConversationOverviewEffect.Remove(conversationId), effect)
    }

    @Test
    fun `post CREATE for a hidden cached conversation increments the unread count and moves the last message date`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(
            ConversationOverviewEffect.Put(cachedConversation.copy(unreadMessagesCount = 3L, lastMessageDate = postDate)),
            effect
        )
    }

    @Test
    fun `post CREATE sets the last message date of a conversation without messages`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE),
            cachedConversations = mapOf(conversationId to cachedConversation.copy(lastMessageDate = null)),
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(
            ConversationOverviewEffect.Put(
                cachedConversation.copy(unreadMessagesCount = 3L, lastMessageDate = postDate)
            ),
            effect
        )
    }

    @Test
    fun `a delayed post CREATE does not move the last message date back`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE, creationDate = Instant.fromEpochSeconds(500)),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(
            ConversationOverviewEffect.Put(cachedConversation.copy(unreadMessagesCount = 3L)),
            effect
        )
    }

    @Test
    fun `post CREATE for a visible conversation marks it as read`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = visible
        )

        assertEquals(ConversationOverviewEffect.MarkRead(conversationId), effect)
    }

    @Test
    fun `an own post for a hidden conversation is ignored`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE, author = User(id = clientId)),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(ConversationOverviewEffect.Ignore, effect)
    }

    @Test
    fun `an own post for a visible conversation still marks it as read`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE, author = User(id = clientId)),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = visible
        )

        assertEquals(ConversationOverviewEffect.MarkRead(conversationId), effect)
    }

    @Test
    fun `a post of another user increments the unread count`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE, author = User(id = 2L)),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(
            ConversationOverviewEffect.Put(cachedConversation.copy(unreadMessagesCount = 3L, lastMessageDate = postDate)),
            effect
        )
    }

    @Test
    fun `post updates other than CREATE are ignored, so a reply is not counted twice`() {
        for (action in listOf(MetisCrudAction.UPDATE, MetisCrudAction.DELETE, MetisCrudAction.NEW_MESSAGE)) {
            val effect = ConversationOverviewUpdateReducer.effectOf(
                update = postUpdate(action),
                cachedConversations = cache,
                clientId = clientId,
                isConversationVisible = notVisible
            )

            assertEquals(ConversationOverviewEffect.Ignore, effect)
        }
    }

    @Test
    fun `post CREATE without a conversation is ignored`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = postUpdate(MetisCrudAction.CREATE, conversation = null),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = visible
        )

        assertEquals(ConversationOverviewEffect.Ignore, effect)
    }

    @Test
    fun `marking messages as read resets the unread count of a cached conversation`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = MarkMessagesRead(conversationId),
            cachedConversations = cache,
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(
            ConversationOverviewEffect.Put(cachedConversation.copy(unreadMessagesCount = 0L)),
            effect
        )
    }

    @Test
    fun `marking messages as read of an unknown conversation is ignored`() {
        val effect = ConversationOverviewUpdateReducer.effectOf(
            update = MarkMessagesRead(conversationId),
            cachedConversations = emptyMap(),
            clientId = clientId,
            isConversationVisible = notVisible
        )

        assertEquals(ConversationOverviewEffect.Ignore, effect)
    }
}
