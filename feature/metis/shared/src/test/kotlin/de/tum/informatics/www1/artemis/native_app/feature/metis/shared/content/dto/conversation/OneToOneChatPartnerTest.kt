package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.humanReadableName
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.humanReadableNameOr
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.humanReadableTitle
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class OneToOneChatPartnerTest {

    private val json = Json { ignoreUnknownKeys = true }

    private val unknownUserName = "Unknown user"

    private val requestingUser = ConversationUser(
        id = 20,
        name = "Current user",
        isRequestingUser = true
    )

    private val otherUser = ConversationUser(
        id = 1234,
        name = "Other user"
    )

    @Test
    fun `one-to-one chat decoded without members has no partner and a blank title`() {
        val conversation = json.decodeFromString<Conversation>("""{"type":"oneToOneChat","id":5}""")

        assertTrue(conversation is OneToOneChat)
        val chat = conversation as OneToOneChat
        assertNull(chat.partner)
        assertEquals("", chat.humanReadableTitle)
        assertEquals("", chat.humanReadableName)
        assertFalse(chat.filterPredicate("Other"))
        assertEquals(unknownUserName, chat.humanReadableNameOr(unknownUserName))
    }

    @Test
    fun `one-to-one chat with only the requesting user never falls back to the requesting user`() {
        val chat = OneToOneChat(id = 6, members = listOf(requestingUser))

        assertNull(chat.partner)
        assertEquals("", chat.humanReadableTitle)
        assertFalse(chat.filterPredicate("Current"))
        assertEquals(unknownUserName, chat.humanReadableNameOr(unknownUserName))
    }

    @Test
    fun `one-to-one chat with a partner keeps the partner as title`() {
        val chat = OneToOneChat(id = 7, members = listOf(requestingUser, otherUser))

        assertEquals(otherUser, chat.partner)
        assertEquals("Other user", chat.humanReadableTitle)
        assertTrue(chat.filterPredicate("other"))
        assertFalse(chat.filterPredicate("Current"))
        assertEquals("Other user", chat.humanReadableNameOr(unknownUserName))
    }

    @Test
    fun `one-to-one chat with a partner whose name is empty falls back to unknown user`() {
        val namelessPartner = ConversationUser(id = 1234, name = "")
        val chat = OneToOneChat(id = 9, members = listOf(requestingUser, namelessPartner))

        assertEquals(namelessPartner, chat.partner)
        assertEquals(unknownUserName, chat.humanReadableNameOr(unknownUserName))
    }

    @Test
    fun `one-to-one chat with a partner without name and blank first and last name falls back to unknown user`() {
        val namelessPartner = ConversationUser(id = 1234, name = null, firstName = "", lastName = "")
        val chat = OneToOneChat(id = 10, members = listOf(requestingUser, namelessPartner))

        assertTrue(chat.humanReadableTitle.isBlank())
        assertEquals(unknownUserName, chat.humanReadableNameOr(unknownUserName))
    }

    @Test
    fun `the unknown user fallback only applies to one-to-one chats`() {
        val groupChat = GroupChat(id = 8)

        assertEquals("", groupChat.humanReadableNameOr(unknownUserName))
    }
}
