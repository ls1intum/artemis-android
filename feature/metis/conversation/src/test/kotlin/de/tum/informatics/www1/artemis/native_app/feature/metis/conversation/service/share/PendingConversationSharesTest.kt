package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.share

import android.net.Uri
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@Category(UnitTest::class)
class PendingConversationSharesTest {

    private val shares = PendingConversationShares()

    private val key = PendingConversationShares.Key("artemis.example", 1, 2)

    private fun add(
        text: String,
        key: PendingConversationShares.Key = this.key,
        username: String = "user",
        files: List<Uri> = emptyList(),
        session: String = "session"
    ) {
        shares.add(key, text, "https://artemis.example/", username, session, files)
    }

    private fun entry(
        text: String,
        username: String = "user",
        files: List<Uri> = emptyList(),
        isCut: Boolean = false,
        session: String = "session",
        generation: Long = 0
    ) = PendingConversationShares.Entry(text, files, isCut, "https://artemis.example/", username, session, generation)

    private fun takeAll(): List<PendingConversationShares.Entry> = generateSequence { shares.take(key) }.toList()

    @Test
    fun `a share is taken exactly once`() {
        add("Shared")

        assertEquals(entry("Shared"), shares.take(key))
        assertNull(shares.take(key))
        assertEquals(emptyMap(), shares.state.value.entries)
    }

    @Test
    fun `shares are taken one by one in their order`() {
        val first = mockk<Uri>()
        val second = mockk<Uri>()
        add("First", files = listOf(first))
        add("", files = listOf(second))
        add("Third")

        assertEquals(listOf(entry("First", files = listOf(first)), entry("", files = listOf(second)), entry("Third")), takeAll())
        assertEquals(emptyMap(), shares.state.value.entries)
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

        assertEquals(keys.drop(1), shares.state.value.entries.keys.toList())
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

        assertEquals(emptyMap(), shares.state.value.entries)
        assertNull(shares.take(key))
    }

    @Test
    fun `the files of a share keep their order`() {
        val files = List(3) { mockk<Uri>() }
        add("", files = files)

        assertEquals(files, shares.take(key)?.files)
    }

    @Test
    fun `the queue removes duplicates before it keeps the first ten files`() {
        val files = List(11) { mockk<Uri>() }
        // Eleven files, but only ten distinct ones.
        add("", files = listOf(files[0]) + files.take(10) + files[1])

        assertEquals(entry("", files = files.take(10)), shares.take(key))
    }

    @Test
    fun `a share of more than ten distinct files is marked as cut, one of exactly ten is not`() {
        val files = List(PendingConversationShares.MAX_FILES_PER_SHARE + 1) { mockk<Uri>() }
        add("", files = files.take(PendingConversationShares.MAX_FILES_PER_SHARE))
        add("", files = files)

        assertEquals(
            listOf(entry("", files = files.take(10)), entry("", files = files.take(10), isCut = true)),
            takeAll()
        )
    }

    @Test
    fun `an entry added before clear is of an old generation, one added after it is current`() {
        add("Before")
        val before = shares.take(key)!!
        shares.clear()
        add("After")
        val after = shares.take(key)!!

        assertFalse(shares.isCurrentGeneration(before))
        assertTrue(shares.isCurrentGeneration(after))
        assertEquals(1, after.generation - before.generation)
    }

    @Test
    fun `waiting entries of an old login session do not take the place of a new share`() {
        (1..5).forEach { add("A $it", session = "a") }
        add("B", session = "b")

        assertEquals(listOf(entry("B", session = "b")), takeAll())
    }

    @Test
    fun `concurrent adds, takes and a clear neither lose nor duplicate an entry`() = runBlocking {
        val keys = (1L..3L).map { PendingConversationShares.Key("artemis.example", 1, it) }
        val taken = ConcurrentLinkedQueue<PendingConversationShares.Entry>()
        repeat(50) { round ->
            val adders = keys.map { key ->
                launch(Dispatchers.Default) {
                    (1..5).forEach { add("$round ${key.conversationId} $it", key = key) }
                }
            }
            val takers = keys.map { key ->
                launch(Dispatchers.Default) {
                    repeat(10) { shares.take(key)?.let(taken::add) }
                }
            }
            val clearer = launch(Dispatchers.Default) { if (round % 10 == 0) shares.clear() }
            (adders + takers + clearer).joinAll()
            keys.forEach { key -> generateSequence { shares.take(key) }.forEach(taken::add) }
        }

        val texts = taken.map { it.text }
        // Nothing is taken twice, and without a clear every share of a round is taken once.
        assertEquals(texts.size, texts.toSet().size)
        (0 until 50).filter { it % 10 != 0 }.forEach { round ->
            val expected = keys.flatMap { key -> (1..5).map { "$round ${key.conversationId} $it" } }.toSet()
            assertEquals(expected, texts.filter { it.startsWith("$round ") }.toSet(), "round $round")
        }
        // An entry carries the generation that was current when it was added, never a later one.
        taken.forEach { assertTrue(it.generation <= shares.state.value.generation) }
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
