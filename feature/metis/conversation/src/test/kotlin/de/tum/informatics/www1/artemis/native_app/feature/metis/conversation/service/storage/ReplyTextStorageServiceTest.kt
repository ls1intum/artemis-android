package de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.feature.metis.conversation.service.storage.impl.ReplyTextStorageServiceImpl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ReplyTextStorageServiceTest {
    private val sessions = TestSessionGate(CoroutineScope(SupervisorJob() + Dispatchers.Default))
    private val token: SessionToken = runBlocking { sessions.login() }.token

    @Test
    fun `older send cannot clear a newer identical draft written through another service instance`() = runTest {
        val older = ReplyTextStorageServiceImpl(RuntimeEnvironment.getApplication(), sessions.gate)
        val newer = ReplyTextStorageServiceImpl(RuntimeEnvironment.getApplication(), sessions.gate)
        older.updateStoredReplyText(token, "revision.example", 9101, 2, 42, "Same body")
        val submitted = older.observeStoredReplyDraft("revision.example", 9101, 2, 42).first()
        newer.updateStoredReplyText(token, "revision.example", 9101, 2, 42, "Interim body")
        newer.updateStoredReplyText(token, "revision.example", 9101, 2, 42, "Same body")

        val surviving = older.clearStoredReplyDraftAfterSend(token, "revision.example", 9101, 2, 42, submitted)

        assertEquals("Same body", surviving!!.text)
        assertNotEquals(submitted.revision, surviving.revision)
        assertEquals(surviving, older.observeStoredReplyDraft("revision.example", 9101, 2, 42).first())
    }

    @Test
    fun `accepted revision clears only its originating host and thread`() = runTest {
        val storage = ReplyTextStorageServiceImpl(RuntimeEnvironment.getApplication(), sessions.gate)
        storage.updateStoredReplyText(token, "origin.example", 9102, 2, 42, "Sent body")
        storage.updateStoredReplyText(token, "origin.example", 9102, 2, null, "Conversation draft")
        storage.updateStoredReplyText(token, "origin.example", 9102, 2, 43, "Other thread")
        storage.updateStoredReplyText(token, "other.example", 9102, 2, 42, "Other server")
        val submitted = storage.observeStoredReplyDraft("origin.example", 9102, 2, 42).first()

        val surviving = storage.clearStoredReplyDraftAfterSend(token, "origin.example", 9102, 2, 42, submitted)

        assertEquals("", surviving!!.text)
        assertEquals("", storage.getStoredReplyText("origin.example", 9102, 2, 42))
        assertEquals("Conversation draft", storage.getStoredReplyText("origin.example", 9102, 2, null))
        assertEquals("Other thread", storage.getStoredReplyText("origin.example", 9102, 2, 43))
        assertEquals("Other server", storage.getStoredReplyText("other.example", 9102, 2, 42))
    }

    @Test
    fun `a draft write that was paused before its commit is discarded once its session ended`() = runTest {
        val storage = ReplyTextStorageServiceImpl(RuntimeEnvironment.getApplication(), sessions.gate)
        storage.updateStoredReplyText(token, "paused.example", 9103, 2, null, "Kept draft")
        val submitted = storage.observeStoredReplyDraft("paused.example", 9103, 2, null).first()
        // The token was captured when the edit started, the session ends before the write commits.
        val capturedToken = token
        sessions.logout()
        sessions.login("other")

        assertFalse(storage.updateStoredReplyText(capturedToken, "paused.example", 9103, 2, null, "Late draft"))
        assertNull(storage.clearStoredReplyDraftAfterSend(capturedToken, "paused.example", 9103, 2, null, submitted))
        assertEquals("Kept draft", storage.getStoredReplyText("paused.example", 9103, 2, null))
    }
}
