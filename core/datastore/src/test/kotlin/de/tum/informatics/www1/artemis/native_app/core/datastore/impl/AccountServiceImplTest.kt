package de.tum.informatics.www1.artemis.native_app.core.datastore.impl

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEnvironment
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionJournal
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionRestoreHook
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.session.StoredCredentials
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.datastore.AccountService
import de.tum.informatics.www1.artemis.native_app.core.datastore.ServerConfigurationService
import io.ktor.http.Url
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * Ends the session through a real [SessionGate], when the user signs out and when the server rejects its credentials.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class AccountServiceImplTest {

    private companion object {
        private const val SERVER_URL = "https://artemis.example"
        private val REQUEST_URL = Url("$SERVER_URL/api/course/courses")
    }

    private val context = RuntimeEnvironment.getApplication()
    private val credentialStore = JwtCredentialStore(context)
    private val journalStore = DataStoreSessionJournalStore(context)

    /**
     * The credentials every ended session was cleaned up with.
     */
    private val endedWith = mutableListOf<String?>()
    private var onCleanup: suspend () -> Unit = {}

    private val environment = object : SessionEnvironment {
        override suspend fun currentServerUrl(): String = SERVER_URL

        override fun cleanups(): List<SessionEndCleanup> = listOf(
            object : SessionEndCleanup {
                override val id: String = "test"
                override val order: Int = 1

                override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) {
                    onCleanup()
                    endedWith += authToken
                }

                override suspend fun hardPurge() = Unit
            }
        )

        override fun restoreHooks(): List<SessionRestoreHook> = emptyList()
    }

    private val token = jwt("kate", validFor = 30.days)

    private suspend fun loggedInService(): AccountServiceImpl {
        journalStore.write(SessionJournal(bootstrapped = true))
        credentialStore.remove()
        val service = AccountServiceImpl(
            SessionGate(journalStore, credentialStore, environment),
            object : ServerConfigurationService {
                override val serverUrl: Flow<String> = flowOf(SERVER_URL)
                override suspend fun updateServerUrl(serverUrl: String) = Unit
            }
        )
        service.storeAccessToken(token, rememberMe = true)
        assertEquals(token, service.loggedInToken())
        return service
    }

    private suspend fun AccountService.loggedInToken(): String? =
        (withTimeout(10.seconds) { authenticationData.first() } as? AccountService.AuthenticationData.LoggedIn)
            ?.authToken

    @Test
    fun `a sign-out is finished even if the screen is left at once`() = runBlocking {
        val service = loggedInService()
        val cleanupStarted = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        onCleanup = {
            cleanupStarted.complete(Unit)
            release.await()
        }

        val screen = launch(Dispatchers.Default) { service.logout() }
        withTimeout(10.seconds) { cleanupStarted.await() }
        screen.cancelAndJoin()
        release.complete(Unit)

        assertNull(service.loggedInToken())
        withTimeout(10.seconds) { service.logout() }
        assertNull(credentialStore.read())
        // A next login waits until the interrupted sign-out is finished.
        onCleanup = {}
        service.storeAccessToken(jwt("bob", validFor = 30.days), rememberMe = true)
        assertEquals(listOf<String?>(token), endedWith)
    }

    @Test
    fun `rejected current credentials end the session with all its local state`() = runBlocking {
        val service = loggedInService()

        service.onSessionRejected(REQUEST_URL, token)

        assertNull(service.loggedInToken())
        assertNull(credentialStore.read())
        assertEquals(listOf<String?>(token), endedWith)
    }

    @Test
    fun `a late rejection of the previous credentials keeps a new login`() = runBlocking {
        val service = loggedInService()
        // The same user, so only the credentials differ.
        val newToken = jwt("kate", validFor = 29.days)
        service.storeAccessToken(newToken, rememberMe = true)

        service.onSessionRejected(REQUEST_URL, token)

        assertEquals(newToken, service.loggedInToken())
        assertEquals(emptyList(), endedWith)
    }

    @Test
    fun `a rejection by another server keeps the session`() = runBlocking {
        val service = loggedInService()

        listOf(
            "https://other.example/api/course/courses",
            "http://artemis.example/api/course/courses",
            "https://artemis.example:8443/api/course/courses",
            "https://artemis.example.evil.example/api/course/courses",
        ).forEach { service.onSessionRejected(Url(it), token) }

        assertEquals(token, service.loggedInToken())
        assertEquals(emptyList(), endedWith)
    }

    @Test
    fun `a renewed token replaces the current one and keeps the session`() = runBlocking {
        val service = loggedInService()
        val renewed = jwt("kate", validFor = 31.days)

        service.onSessionRenewed(REQUEST_URL, token, renewed)

        assertEquals(renewed, service.loggedInToken())
        assertEquals(StoredCredentials(renewed, persistent = true), credentialStore.read())
        assertEquals(emptyList(), endedWith)
    }

    @Test
    fun `a token of another server or for other credentials renews nothing`() = runBlocking {
        val service = loggedInService()
        val renewed = jwt("kate", validFor = 31.days)

        service.onSessionRenewed(Url("https://other.example/api/course/courses"), token, renewed)
        service.onSessionRenewed(REQUEST_URL, jwt("kate", validFor = 3.days), renewed)

        assertEquals(token, service.loggedInToken())
    }

    private fun jwt(subject: String, validFor: Duration): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        fun part(json: String) = encoder.encodeToString(json.toByteArray())
        val expiresAt = (Clock.System.now() + validFor).epochSeconds
        return "${part("""{"alg":"none"}""")}.${part("""{"sub":"$subject","exp":$expiresAt}""")}.signature"
    }
}
