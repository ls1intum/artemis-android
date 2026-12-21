package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share

import android.net.Uri
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import io.mockk.mockk
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
class PendingConversationSharesTest {

    private val shares = PendingConversationShares()

    private val key = PendingConversationShares.Key("artemis.example", 1, 2)

    private fun add(
        text: String,
        key: PendingConversationShares.Key = this.key,
        username: String = "user",
        image: Uri? = null
    ) {
        shares.add(key, text, "https://artemis.example/", username, image)
    }

    private fun entry(text: String, username: String = "user", image: Uri? = null) =
        PendingConversationShares.Entry(text, image, "https://artemis.example/", username)

    private fun takeAll(): List<PendingConversationShares.Entry> = generateSequence { shares.take(key) }.toList()

    @Test
    fun `a share is taken exactly once`() {
        add("Shared")

        assertEquals(entry("Shared"), shares.take(key))
        assertNull(shares.take(key))
        assertEquals(emptyMap(), shares.entries.value)
    }

    @Test
    fun `shares are taken one by one in their order`() {
        val first = mockk<Uri>()
        val second = mockk<Uri>()
        add("First", image = first)
        add("", image = second)
        add("Third")

        assertEquals(listOf(entry("First", image = first), entry("", image = second), entry("Third")), takeAll())
        assertEquals(emptyMap(), shares.entries.value)
    }

    @Test
    fun `a share of another account replaces the waiting shares`() {
        add("First")
        add("Second")
        add("Third", username = "other")

        assertEquals(listOf(entry("Third", username = "other")), takeAll())
    }

    @Test
    fun `at most five shares wait for a conversation, further ones are ignored`() {
        (1..6).forEach { add("Share $it") }

        assertEquals((1..5).map { entry("Share $it") }, takeAll())
    }

    @Test
    fun `the text of a share is capped`() {
        add("a".repeat(PendingConversationShares.MAX_TEXT_LENGTH + 1))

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

    @Test
    fun `markdown is appended as a whole or not at all`() {
        val markdown = "![image.png](https://artemis.example/api/files/image.png)"
        val room = PendingConversationShares.MAX_TEXT_LENGTH - markdown.length - 2

        assertEquals(markdown, PendingConversationShares.appendWholeToDraft("", markdown))
        assertEquals("a".repeat(room) + "\n\n" + markdown, PendingConversationShares.appendWholeToDraft("a".repeat(room), markdown))
        assertNull(PendingConversationShares.appendWholeToDraft("a".repeat(room + 1), markdown))
        assertNull(PendingConversationShares.appendWholeToDraft("a".repeat(5000), markdown))
    }
}
