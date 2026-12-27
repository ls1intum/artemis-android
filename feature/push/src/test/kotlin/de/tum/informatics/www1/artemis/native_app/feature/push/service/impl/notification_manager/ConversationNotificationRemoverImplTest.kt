package de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager

import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.push.service.CommunicationNotificationManager
import io.mockk.coVerify
import io.mockk.confirmVerified
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category

@Category(UnitTest::class)
class ConversationNotificationRemoverImplTest {

    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Test
    fun `removes nothing without a session`() = runTest {
        val communicationNotificationManager = mockk<CommunicationNotificationManager>(relaxed = true)

        ConversationNotificationRemoverImpl(communicationNotificationManager, sessions.gate)
            .removeConversationNotifications(courseId = 4, conversationId = 7)

        confirmVerified(communicationNotificationManager)
    }

    @Test
    fun `removes the communications of exactly the given conversation`() = runTest {
        sessions.login()
        val communicationNotificationManager = mockk<CommunicationNotificationManager>(relaxed = true)
        val remover = ConversationNotificationRemoverImpl(communicationNotificationManager, sessions.gate)

        remover.removeConversationNotifications(courseId = 4, conversationId = 7)

        coVerify(exactly = 1) {
            communicationNotificationManager.deleteConversationCommunications(courseId = 4, conversationId = 7)
        }
        confirmVerified(communicationNotificationManager)
    }
}
