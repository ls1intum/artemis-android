package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournal
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionPhase
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * A JWT without a login name cannot identify a session and is never admitted.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class JwtCredentialStoreTest {

    private companion object {
        private const val SERVER_URL = "https://artemis.example/"
    }

    private val context = RuntimeEnvironment.getApplication()
    private val credentialStore = JwtCredentialStore(context)
    private val journalStore = DataStoreSessionJournalStore(context)

    private val environment = object : SessionEnvironment {
        override suspend fun currentServerUrl(): String = SERVER_URL

        override fun cleanups(): List<SessionEndCleanup> = emptyList()

        override fun restoreHooks(): List<SessionRestoreHook> = emptyList()
    }

    private fun jwt(subject: String?): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val expiresAt = (Clock.System.now() + 30.days).epochSeconds
        val subjectClaim = subject?.let { "\"sub\":\"$it\"," }.orEmpty()
        val header = encoder.encodeToString("""{"alg":"none","typ":"JWT"}""".toByteArray())
        val payload = encoder.encodeToString("""{$subjectClaim"exp":$expiresAt}""".toByteArray())
        return "$header.$payload.signature"
    }

    private suspend fun reset() {
        journalStore.write(SessionJournal(bootstrapped = true))
        credentialStore.remove()
    }

    @Test
    fun `a jwt without a login name cannot be decoded`() {
        assertNull(credentialStore.decode(jwt(subject = "  ")))
        assertNull(credentialStore.decode(jwt(subject = "")))
        assertNull(credentialStore.decode(jwt(subject = null)))
        assertEquals("alice", credentialStore.decode(jwt(subject = "alice"))?.loginName)
    }

    @Test
    fun `a session with a blank login name is not begun`() = runBlocking {
        reset()
        val gate = SessionGate(journalStore, credentialStore, environment)

        assertFailsWith<IllegalArgumentException> { gate.begin(SERVER_URL, jwt(subject = " "), persistent = true) }

        assertNull(credentialStore.read())
        assertNull(withTimeout(10.seconds) { gate.sessions.first() })
        assertEquals(SessionPhase.LoggedOut, journalStore.read().phase)
    }

    @Test
    fun `stored credentials with a blank login name are not restored on startup`() = runBlocking {
        // A session journaled as ready whose stored JWT has no login name.
        reset()
        journalStore.write(
            SessionJournal(
                generation = 1,
                credentialRevision = 1,
                phase = SessionPhase.Ready(SessionToken(SERVER_URL, "", 1), revision = 1, persistent = true),
                bootstrapped = true
            )
        )
        credentialStore.write(jwt(subject = " "), persistent = true)

        val gate = SessionGate(journalStore, credentialStore, environment)

        assertNull(withTimeout(10.seconds) { gate.awaitSnapshot() })
        assertNull(credentialStore.read())
        assertEquals(SessionPhase.LoggedOut, journalStore.read().phase)
    }

    @Test
    fun `stored credentials with a blank login name are not restored by the upgrade bootstrap`() = runBlocking {
        reset()
        journalStore.write(SessionJournal())
        credentialStore.write(jwt(subject = ""), persistent = true)

        val gate = SessionGate(journalStore, credentialStore, environment)

        assertNull(withTimeout(10.seconds) { gate.awaitSnapshot() })
        assertNull(credentialStore.read())
    }
}
