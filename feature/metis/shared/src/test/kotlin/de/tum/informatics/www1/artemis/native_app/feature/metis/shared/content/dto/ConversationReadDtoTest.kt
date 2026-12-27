package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.data.service.impl.JsonProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class ConversationReadDtoTest {

    private val json = JsonProvider().applicationJsonConfiguration

    @Test
    fun `decodes the conversation ids sent by the server`() {
        val dto = json.decodeFromString(ConversationReadDto.serializer(), """{"conversationIds":[1,2]}""")

        assertEquals(listOf(1L, 2L), dto.conversationIds)
    }

    @Test
    fun `decodes a payload without ids as no conversations`() {
        val dto = json.decodeFromString(ConversationReadDto.serializer(), "{}")

        assertEquals(emptyList<Long>(), dto.conversationIds)
    }
}
