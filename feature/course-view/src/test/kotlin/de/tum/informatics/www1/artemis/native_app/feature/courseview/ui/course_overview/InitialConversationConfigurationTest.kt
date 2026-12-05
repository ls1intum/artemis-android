package de.tum.informatics.www1.artemis.native_app.feature.courseview.ui.course_overview

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.feature.metis.IgnoreCustomBackHandling
import de.tum.informatics.www1.artemis.native_app.feature.metis.NavigateToUserConversation
import de.tum.informatics.www1.artemis.native_app.feature.metis.NothingOpened
import de.tum.informatics.www1.artemis.native_app.feature.metis.OpenedConversation
import org.junit.Test
import org.junit.experimental.categories.Category
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Where back navigates to from a conversation that was opened by a link.
 */
@Category(UnitTest::class)
class InitialConversationConfigurationTest {

    @Test
    fun `conversation opened from outside the app goes back to the conversation overview`() {
        val configuration = getInitialConversationConfiguration(
            conversationId = 275,
            postId = null,
            username = null,
            userId = null,
            openCommunication = true
        )

        assertIs<OpenedConversation>(configuration)
        assertEquals(275L, configuration.conversationId)
        assertEquals(NothingOpened, configuration.prevConfiguration)
    }

    @Test
    fun `conversation opened by a link within the app goes back to the previous screen`() {
        val configuration = getInitialConversationConfiguration(
            conversationId = 275,
            postId = null,
            username = null,
            userId = null,
            openCommunication = false
        )

        assertIs<OpenedConversation>(configuration)
        assertEquals(IgnoreCustomBackHandling, configuration.prevConfiguration)
    }

    @Test
    fun `thread and direct message links keep their back navigation`() {
        val thread = getInitialConversationConfiguration(
            conversationId = 275,
            postId = 51,
            username = null,
            userId = null,
            openCommunication = false
        )
        assertIs<OpenedConversation>(thread)
        val conversation = assertIs<OpenedConversation>(thread.prevConfiguration)
        assertEquals(NothingOpened, conversation.prevConfiguration)

        val directMessage = getInitialConversationConfiguration(
            conversationId = null,
            postId = null,
            username = null,
            userId = 84,
            openCommunication = false
        )
        assertIs<NavigateToUserConversation>(directMessage)
        assertEquals(IgnoreCustomBackHandling, directMessage.prevConfiguration)

        assertEquals(
            NothingOpened,
            getInitialConversationConfiguration(null, null, null, null, openCommunication = true)
        )
    }
}
