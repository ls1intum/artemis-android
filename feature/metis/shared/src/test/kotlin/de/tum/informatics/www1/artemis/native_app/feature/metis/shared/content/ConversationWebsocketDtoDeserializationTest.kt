package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.ConversationWebsocketDto
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation.OneToOneChat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
@Category(UnitTest::class)
class ConversationWebsocketDtoDeserializationTest {

    private val json = JsonProvider().applicationJsonConfiguration

    // Shape of the membership update the Artemis server sends when a reply is posted to a thread
    // (ConversationWebsocketDTO with a reduced conversation, see ConversationService.sendToConversationMembershipChannel).
    private val newMessagePayload = """
        {
          "conversation": {
            "type": "oneToOneChat",
            "id": 275,
            "creationDate": "2026-09-30T21:34:24.629Z",
            "lastMessageDate": "2026-12-06T08:55:08.538Z",
            "isCreator": false,
            "isMember": true,
            "unknownFutureField": "ignored"
          },
          "action": "NEW_MESSAGE"
        }
    """.trimIndent()

    @Test
    fun `a membership update with action NEW_MESSAGE is decoded`() {
        val dto = json.decodeFromString(ConversationWebsocketDto.serializer(), newMessagePayload)

        assertEquals(MetisCrudAction.NEW_MESSAGE, dto.action)
        assertEquals(275L, dto.conversation.id)
        assertTrue(dto.conversation is OneToOneChat)
    }
}
