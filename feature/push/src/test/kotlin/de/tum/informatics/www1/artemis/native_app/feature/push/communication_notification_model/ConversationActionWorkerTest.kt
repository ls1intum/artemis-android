package de.tum.informatics.www1.artemis.native_app.feature.push.communication_notification_model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import androidx.work.Data
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionGate
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionWork.putSessionToken
import de.tum.informatics.www1.artemis.native_app.core.common.test.UnitTest
import de.tum.informatics.www1.artemis.native_app.core.test.TestSessionGate
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.metis.shared.service.network.ConversationService
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mark_as_read.MarkConversationAsReadWorker
import de.tum.informatics.www1.artemis.native_app.feature.push.service.impl.notification_manager.mute.MuteConversationWorker
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.net.UnknownHostException
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

/**
 * The mute and mark as read actions of a notification run as work, the notification is already gone when it runs.
 */
@Category(UnitTest::class)
@RunWith(RobolectricTestRunner::class)
class ConversationActionWorkerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    /**
     * The token of the first session a fresh [TestSessionGate] admits for "student".
     */
    private val studentToken = SessionToken("https://artemis.example", "student", 1)

    private fun sessions(recovery: CompletableDeferred<Unit>? = null) = TestSessionGate(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
        serverUrl = "https://artemis.example",
        recovery = recovery
    )

    @Test
    fun `the action waits until the session has been restored`() = runBlocking {
        for (action in Action.entries) {
            val beforeRestart = sessions()
            assertEquals(studentToken, beforeRestart.login("student").token)
            // The process was started for the work, the session is restored asynchronously.
            val recovery = CompletableDeferred<Unit>()
            val restarted = beforeRestart.restart(CoroutineScope(SupervisorJob() + Dispatchers.Default), recovery)
            val service = service(NetworkResponse.Response(true))

            val result = async(Dispatchers.Default) { worker(action, restarted.gate, service).doWork() }
            delay(200)
            assertFalse(result.isCompleted)
            assertNoRequest(service)
            recovery.complete(Unit)

            assertEquals(ListenableWorker.Result.success(), withTimeout(TEST_TIMEOUT) { result.await() })
            assertRequest(action, service)
        }
    }

    @Test
    fun `the action fails without a request when the user is logged out`() = runBlocking {
        for (action in Action.entries) {
            val service: ConversationService = mockk()

            val result = withTimeout(TEST_TIMEOUT) {
                worker(action, sessions().gate, service).doWork()
            }

            assertEquals(ListenableWorker.Result.failure(), result)
            assertNoRequest(service)
        }
    }

    @Test
    fun `the action of another session fails without a request`() = runBlocking {
        for (action in Action.entries) {
            val sessions = sessions()
            sessions.login("student")
            sessions.logout()
            // The same user logs in again: a new session, the work belongs to the ended one.
            val newSession = sessions.login("student")
            assertTrue(newSession.token != studentToken)
            val service: ConversationService = mockk()

            val result = withTimeout(TEST_TIMEOUT) { worker(action, sessions.gate, service).doWork() }

            assertEquals(ListenableWorker.Result.failure(), result)
            assertNoRequest(service)
        }
    }

    @Test
    fun `the action of an older app version without a session fails without a request`() = runBlocking {
        for (action in Action.entries) {
            val sessions = sessions()
            sessions.login("student")
            val service: ConversationService = mockk()

            val result = withTimeout(TEST_TIMEOUT) {
                worker(action, sessions.gate, service, token = null).doWork()
            }

            assertEquals(ListenableWorker.Result.failure(), result)
            assertNoRequest(service)
        }
    }

    @Test
    fun `the action sends no request when the session ends between its validation and the request`() = runBlocking {
        for (action in Action.entries) {
            val sessions = sessions()
            sessions.login("student")
            // The session ends right after the worker validated it.
            val gate: SessionGate = mockk {
                coEvery { awaitSnapshot() } coAnswers {
                    val snapshot = sessions.gate.awaitSnapshot()
                    sessions.logout()
                    snapshot
                }
                every { isCurrent(any(), any(), any()) } answers {
                    sessions.gate.isCurrent(firstArg(), secondArg(), thirdArg())
                }
            }
            val service: ConversationService = mockk()

            val result = withTimeout(TEST_TIMEOUT) { worker(action, gate, service).doWork() }

            assertEquals(ListenableWorker.Result.failure(), result)
            assertNoRequest(service)
        }
    }

    @Test
    fun `the action is retried when the session is not restored in time`() = runBlocking {
        for (action in Action.entries) {
            val service: ConversationService = mockk()

            val result = withTimeout(TEST_TIMEOUT) {
                worker(action, sessions(recovery = CompletableDeferred()).gate, service).doWork()
            }

            assertEquals(ListenableWorker.Result.retry(), result)
            assertNoRequest(service)
        }
    }

    @Test
    fun `the action is retried after a network error`() = runBlocking {
        assertResult(NetworkResponse.Failure(UnknownHostException("artemis.example")), ListenableWorker.Result.retry())
    }

    @Test
    fun `the action is retried after a server error`() = runBlocking {
        assertResult(httpFailure(HttpStatusCode.ServiceUnavailable), ListenableWorker.Result.retry())
        assertResult(httpFailure(HttpStatusCode.TooManyRequests), ListenableWorker.Result.retry())
        assertResult(httpFailure(HttpStatusCode.RequestTimeout), ListenableWorker.Result.retry())
    }

    @Test
    fun `the action fails when the server rejects it`() = runBlocking {
        assertResult(httpFailure(HttpStatusCode.Forbidden), ListenableWorker.Result.failure())
        assertResult(httpFailure(HttpStatusCode.Unauthorized), ListenableWorker.Result.failure())
        assertResult(httpFailure(HttpStatusCode.NotFound), ListenableWorker.Result.failure())
    }

    @Test
    fun `the action succeeds when the server accepts it`() = runBlocking {
        assertResult(NetworkResponse.Response(true), ListenableWorker.Result.success())
    }

    private fun assertNoRequest(service: ConversationService) {
        coVerify(exactly = 0) { service.markConversationMuted(any(), any(), any(), any(), any()) }
        coVerify(exactly = 0) { service.markConversationAsRead(any(), any(), any(), any()) }
    }

    private fun assertRequest(action: Action, service: ConversationService) {
        when (action) {
            // The credentials of the session that scheduled the work, the test JWT is the login name.
            Action.MUTE -> coVerify { service.markConversationMuted(3, 11, true, "student", "https://artemis.example") }
            Action.MARK_AS_READ -> coVerify { service.markConversationAsRead(3, 11, "student", "https://artemis.example") }
        }
    }

    private suspend fun assertResult(response: NetworkResponse<Boolean>, expected: ListenableWorker.Result) {
        for (action in Action.entries) {
            val sessions = sessions()
            sessions.login("student")
            val result = withTimeout(TEST_TIMEOUT) {
                worker(action, sessions.gate, service(response)).doWork()
            }
            assertEquals(expected, result, "$action with $response")
        }
    }

    private fun httpFailure(status: HttpStatusCode): NetworkResponse<Boolean> {
        val response: HttpResponse = mockk(relaxed = true) {
            every { this@mockk.status } returns status
        }
        return NetworkResponse.Failure(ResponseException(response, ""))
    }

    private fun service(response: NetworkResponse<Boolean>): ConversationService = mockk {
        coEvery { markConversationMuted(any(), any(), any(), any(), any()) } returns response
        coEvery { markConversationAsRead(any(), any(), any(), any()) } returns response
    }

    private fun worker(
        action: Action,
        sessionGate: SessionGate,
        service: ConversationService,
        token: SessionToken? = studentToken
    ): CoroutineWorker {
        val input = Data.Builder()
            .apply { if (token != null) putSessionToken(token) }
            .putLong("course_id", 3L)
            .putLong("conversation_id", 11L)
            .build()
        val parameters: WorkerParameters = mockk(relaxed = true) {
            every { inputData } returns input
        }
        return when (action) {
            Action.MUTE -> MuteConversationWorker(context, parameters, sessionGate, service)
            Action.MARK_AS_READ -> MarkConversationAsReadWorker(context, parameters, sessionGate, service)
        }
    }

    private companion object {
        // Bounds every wait, the session timeout of the workers is 10 s.
        val TEST_TIMEOUT = 30.seconds
    }

    private enum class Action {
        MUTE,
        MARK_AS_READ
    }
}
