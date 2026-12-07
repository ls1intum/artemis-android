package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import org.robolectric.RuntimeEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.RetireReason
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournal
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionPhase
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals

@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class DataStoreSessionJournalStoreTest {

    private val token = SessionToken("https://artemis.example/", "alice", 3)

    @Test
    fun `every phase survives a round trip and replaces the previous one`() = runBlocking {
        val store = DataStoreSessionJournalStore(RuntimeEnvironment.getApplication())
        val phases = listOf(
            SessionPhase.Starting(token, revision = 5, persistent = true, provisional = true, refresh = false),
            SessionPhase.Ready(token, revision = 5, persistent = false),
            SessionPhase.Retiring(
                token,
                RetireReason.LOGIN_ABORTED,
                credentialsRemoved = true,
                cleanupDone = setOf("push", "metis")
            ),
            SessionPhase.Starting(token, revision = 6, persistent = false, provisional = false, refresh = true),
            SessionPhase.LoggedOut
        )

        for (index in phases.indices) {
            val phase = phases[index]
            val journal = SessionJournal(
                generation = 3L + index,
                credentialRevision = 5L + index,
                phase = phase,
                bootstrapped = index % 2 == 0
            )
            store.write(journal)
            assertEquals(journal, store.read())
        }
    }
}
