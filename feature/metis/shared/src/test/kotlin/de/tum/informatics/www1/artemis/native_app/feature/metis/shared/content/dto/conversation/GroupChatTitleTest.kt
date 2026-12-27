package de.tum.informatics.www1.artemis.native_app.feature.metis.shared.content.dto.conversation

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.ui.localizedHumanReadableName
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class GroupChatTitleTest {

    private val requestingUser = ConversationUser(id = 1, name = "Current user", isRequestingUser = true)

    private val others = listOf("Ada", "Ben", "Cem", "Dana").mapIndexed { index, name ->
        ConversationUser(id = 2L + index, name = name)
    }

    @Test
    fun `a group chat without a name is called like its other members`() {
        assertEquals("Ada, Ben", titleOf(others.take(2)))
        assertEquals("Ada, Ben", titleOf(others.take(2), name = ""))
    }

    @Test
    fun `a large group chat names two members and counts the rest`() {
        assertEquals("Ada, Ben, 1 other", titleOf(others.take(3)))
        assertEquals("Ada, Ben, 2 others", titleOf(others))
    }

    @Test
    fun `a group chat that everyone else has left is only for the user`() {
        assertEquals("Only you", titleOf(emptyList()))
    }

    @Test
    fun `a named group chat keeps its name`() {
        assertEquals("Study group", titleOf(others, name = "Study group"))
    }

    @Test
    fun `the search finds every other member but not the user`() {
        val chat = GroupChat(members = listOf(requestingUser) + others)

        assertTrue(chat.filterPredicate("dana"))
        assertFalse(chat.filterPredicate("current"))
    }

    private fun titleOf(others: List<ConversationUser>, name: String? = null): String {
        val resources = ApplicationProvider.getApplicationContext<Context>().resources
        return GroupChat(name = name, members = listOf(requestingUser) + others).localizedHumanReadableName(resources)
    }
}
