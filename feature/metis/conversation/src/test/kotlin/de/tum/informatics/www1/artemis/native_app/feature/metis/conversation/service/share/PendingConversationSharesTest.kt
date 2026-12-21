package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
class PendingConversationSharesTest {

    private val shares = PendingConversationShares()

    private val key = PendingConversationShares.Key("artemis.example", 1, 2)

    private fun add(text: String, key: PendingConversationShares.Key = this.key, username: String = "user") {
        shares.add(key, text, "https://artemis.example/", username)
    }

    @Test
    fun `a share is taken exactly once`() {
        add("Shared")

        assertEquals(PendingConversationShares.Entry("Shared", "https://artemis.example/", "user"), shares.take(key))
        assertNull(shares.take(key))
        assertEquals(emptyMap(), shares.entries.value)
    }

    @Test
    fun `a second share before taking is appended after an empty line`() {
        add("First")
        add("Second")

        assertEquals("First\n\nSecond", shares.take(key)?.text)
    }

    @Test
    fun `a share of another account replaces the waiting text`() {
        add("First")
        add("Second", username = "other")

        assertEquals(PendingConversationShares.Entry("Second", "https://artemis.example/", "other"), shares.take(key))
    }

    @Test
    fun `appended shares are capped`() {
        add("a".repeat(4990))
        add("b".repeat(20))

        val text = shares.take(key)?.text
        assertEquals(PendingConversationShares.MAX_TEXT_LENGTH, text?.length)
        assertEquals("a".repeat(4990) + "\n\n" + "b".repeat(8), text)
    }

    @Test
    fun `a full share keeps its text when more is shared`() {
        add("a".repeat(PendingConversationShares.MAX_TEXT_LENGTH))
        add("b")

        assertEquals("a".repeat(PendingConversationShares.MAX_TEXT_LENGTH), shares.take(key)?.text)
    }

    @Test
    fun `at most three destinations wait, the oldest is dropped`() {
        val keys = (1L..4L).map { PendingConversationShares.Key("artemis.example", 1, it) }
        keys.forEach { add("To ${it.conversationId}", key = it) }

        assertEquals(keys.drop(1), shares.entries.value.keys.toList())
        assertNull(shares.take(keys.first()))
    }

    @Test
    fun `sharing again keeps the place of a destination`() {
        val keys = (1L..3L).map { PendingConversationShares.Key("artemis.example", 1, it) }
        keys.forEach { add("To ${it.conversationId}", key = it) }
        add("Again", key = keys.first())
        add("To 4", key = PendingConversationShares.Key("artemis.example", 1, 4))

        assertNull(shares.take(keys.first()))
        assertEquals("To 2", shares.take(keys[1])?.text)
    }

    @Test
    fun `the same conversation on another server is another destination`() {
        add("Here")
        add("There", key = key.copy(serverHost = "other.example"))

        assertEquals("Here", shares.take(key)?.text)
        assertEquals("There", shares.take(key.copy(serverHost = "other.example"))?.text)
    }

    @Test
    fun `clear drops every share`() {
        add("First")
        add("Second", key = key.copy(conversationId = 3))

        shares.clear()

        assertEquals(emptyMap(), shares.entries.value)
        assertNull(shares.take(key))
    }

    @Test
    fun `truncate does not split a surrogate pair`() {
        val emoji = "\uD83D\uDE00"

        assertEquals("ab", PendingConversationShares.truncate("ab$emoji", 3))
        assertEquals("ab$emoji", PendingConversationShares.truncate("ab$emoji", 4))
        assertEquals("abc", PendingConversationShares.truncate("abc", 3))
        assertEquals("", PendingConversationShares.truncate("abc", 0))
    }

    @Test
    fun `appending to a draft separates it from text that is not blank`() {
        assertEquals("Draft\n\nShared", PendingConversationShares.appendToDraft("Draft", "Shared"))
        assertEquals("Shared", PendingConversationShares.appendToDraft("", "Shared"))
        assertEquals("  Shared", PendingConversationShares.appendToDraft("  ", "Shared"))
        assertNull(PendingConversationShares.appendToDraft("a".repeat(4998), "Shared"))
    }
}
